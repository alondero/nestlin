package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.toUnsignedInt
import javafx.animation.Animation
import javafx.animation.KeyFrame
import javafx.animation.Timeline
import javafx.event.EventHandler
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.ListCell
import javafx.scene.control.ListView
import javafx.scene.control.TextField
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.input.MouseEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.text.Font
import javafx.scene.text.Text
import javafx.stage.Stage
import javafx.util.Duration
import java.util.TreeSet

enum class MemoryRegion { RAM, PPU, APU_IO, CART }

class MemoryEditorWindow(
    private val peek: (Int) -> Byte,
    private val poke: (Int, Byte) -> Unit,
) {

    private val editState = HexEditState()

    val stage = Stage()

    private val monoFont: Font = Font.font("Monospaced", 13.0)

    private val goToAddressField = TextField().apply {
        promptText = "Go to address (e.g. \$2000)"
        prefWidth = SCENE_WIDTH
        padding = Insets(4.0, 6.0, 4.0, 6.0)
        setOnAction { commitGoToAddress() }
        focusedProperty().addListener { _, _, hasFocus ->
            if (!hasFocus) commitGoToAddress()
        }
    }

    private val listView = ListView<Int>().apply {
        items.setAll((0 until ROWS).toList())
        isFocusTraversable = true
        cellFactory = javafx.util.Callback {
            object : ListCell<Int>() {
                init {
                    font = monoFont
                    minWidth = SCENE_WIDTH
                }
                override fun updateItem(item: Int?, empty: Boolean) {
                    super.updateItem(item, empty)
                    if (empty || item == null) {
                        text = null
                        graphic = null
                    } else {
                        text = null
                        graphic = renderRow(
                            item, peek, ::currentDirection, ::currentAge, monoFont,
                            editState.selectedAddress, editState.pendingNibble, ::onByteClicked,
                        )
                    }
                }
            }
        }
        addEventFilter(KeyEvent.KEY_PRESSED) { event -> handleKeyPressed(event) }
    }

    private val refreshTimer = Timeline(
        KeyFrame(Duration.millis(REFRESH_INTERVAL_MS), EventHandler { onRefreshTick() })
    ).apply { cycleCount = Animation.INDEFINITE }

    private var previousVisibleBytes: ByteArray? = null
    private var visibleAddresses: IntArray = IntArray(0)

    private val highlightDirection = HashMap<Int, Direction>()
    private val highlightAge = HashMap<Int, Int>()

    private var forceFullFlash: Boolean = false

    init {
        stage.title = "Memory Editor"
        val root = VBox(goToAddressField, listView).apply {
            VBox.setVgrow(listView, Priority.ALWAYS)
        }
        stage.scene = Scene(root, SCENE_WIDTH, SCENE_HEIGHT)
        stage.onShown = EventHandler { refreshTimer.play() }
        stage.onHidden = EventHandler { refreshTimer.stop() }
    }

    fun show() {
        if (stage.isShowing) stage.toFront() else stage.show()
    }

    fun markAllChanged() {
        forceFullFlash = true
        previousVisibleBytes = null
    }

    private fun onRefreshTick() {
        val visibleAddrs = computeVisibleAddresses()
        val newVisibleBytes = ByteArray(visibleAddrs.size)
        for ((i, addr) in visibleAddrs.withIndex()) {
            newVisibleBytes[i] = peek(addr)
        }

        val snapshot = if (
            previousVisibleBytes != null &&
            previousVisibleBytes!!.size == newVisibleBytes.size
        ) {
            MemorySnapshot.diff(previousVisibleBytes!!, newVisibleBytes)
        } else {
            MemorySnapshot(newVisibleBytes, Array(newVisibleBytes.size) { Direction.UNCHANGED })
        }

        val justForced: Set<Int> = if (forceFullFlash) {
            forceFullFlash = false
            for (addr in visibleAddrs) {
                highlightDirection[addr] = Direction.UP
                highlightAge[addr] = FADE_TICKS
            }
            visibleAddrs.toHashSet()
        } else {
            emptySet()
        }

        for ((i, addr) in visibleAddrs.withIndex()) {
            if (addr in justForced) continue
            val direction = snapshot.directions[i]
            if (direction == Direction.UNCHANGED) {
                val age = highlightAge[addr] ?: 0
                if (age > 0) {
                    val newAge = age - 1
                    if (newAge == 0) {
                        highlightAge.remove(addr)
                        highlightDirection.remove(addr)
                    } else {
                        highlightAge[addr] = newAge
                    }
                }
            } else {
                highlightDirection[addr] = direction
                highlightAge[addr] = FADE_TICKS
            }
        }

        val visibleSet = visibleAddrs.toSet()
        val toDrop = ArrayList<Int>()
        for (addr in highlightAge.keys) {
            if (addr !in visibleSet) {
                val age = highlightAge[addr] ?: 0
                if (age > 0) {
                    val newAge = age - 1
                    if (newAge == 0) {
                        toDrop.add(addr)
                    } else {
                        highlightAge[addr] = newAge
                    }
                } else {
                    toDrop.add(addr)
                }
            }
        }
        for (addr in toDrop) {
            highlightAge.remove(addr)
            highlightDirection.remove(addr)
        }

        previousVisibleBytes = newVisibleBytes
        visibleAddresses = visibleAddrs
        listView.refresh()
    }

    private fun computeVisibleAddresses(): IntArray {
        val rows = TreeSet<Int>()
        listView.lookupAll(".list-cell").forEach { node ->
            if (node is ListCell<*>) {
                val idx = node.index
                if (idx >= 0 && idx < ROWS) rows.add(idx)
            }
        }
        val sortedRows = rows.toIntArray()
        val addrs = IntArray(sortedRows.size * 16)
        for ((i, row) in sortedRows.withIndex()) {
            val base = row * 16
            for (j in 0 until 16) {
                addrs[i * 16 + j] = base + j
            }
        }
        return addrs
    }

    private fun currentDirection(addr: Int): Direction =
        highlightDirection[addr] ?: Direction.UNCHANGED

    private fun currentAge(addr: Int): Int =
        highlightAge[addr] ?: 0


    private fun onByteClicked(addr: Int) {
        editState.select(addr)
        listView.requestFocus()
        listView.refresh()
    }

    private fun handleKeyPressed(event: KeyEvent) {
        val nibble = hexDigit(event.code)
        when {
            nibble != null && editState.selectedAddress != null -> {
                val pokeRequest = editState.typeHexDigit(nibble)
                if (pokeRequest != null) applyPoke(pokeRequest)
                listView.refresh()
                event.consume()
            }
            event.code == KeyCode.LEFT -> moveSelection(dCol = -1, dRow = 0, event)
            event.code == KeyCode.RIGHT -> moveSelection(dCol = 1, dRow = 0, event)
            event.code == KeyCode.UP -> moveSelection(dCol = 0, dRow = -1, event)
            event.code == KeyCode.DOWN -> moveSelection(dCol = 0, dRow = 1, event)
            event.code == KeyCode.ESCAPE && editState.selectedAddress != null -> {
                editState.clearSelection()
                listView.refresh()
                event.consume()
            }
        }
    }

    private fun moveSelection(dCol: Int, dRow: Int, event: KeyEvent) {
        if (editState.selectedAddress == null) return
        editState.move(dCol, dRow)
        editState.selectedAddress?.let {
            val row = it / 16
            if (!isRowVisible(row)) listView.scrollTo(row)
        }
        listView.refresh()
        event.consume()
    }

    private fun commitGoToAddress() {
        val addr = parseAddress(goToAddressField.text) ?: return
        val row = addr / 16
        val clampedRow = row.coerceIn(0, ROWS - 1)
        listView.scrollTo(clampedRow)
        editState.select(addr)
        listView.requestFocus()
        goToAddressField.clear()
        listView.refresh()
    }

    private fun isRowVisible(row: Int): Boolean =
        listView.lookupAll(".list-cell").any { it is ListCell<*> && it.index == row }

    private fun applyPoke(request: HexEditState.Poke) {
        poke(request.address, request.value.toByte())
    }

    companion object {

        fun hexDigit(code: KeyCode): Int? = when (code) {
            KeyCode.DIGIT0, KeyCode.NUMPAD0 -> 0
            KeyCode.DIGIT1, KeyCode.NUMPAD1 -> 1
            KeyCode.DIGIT2, KeyCode.NUMPAD2 -> 2
            KeyCode.DIGIT3, KeyCode.NUMPAD3 -> 3
            KeyCode.DIGIT4, KeyCode.NUMPAD4 -> 4
            KeyCode.DIGIT5, KeyCode.NUMPAD5 -> 5
            KeyCode.DIGIT6, KeyCode.NUMPAD6 -> 6
            KeyCode.DIGIT7, KeyCode.NUMPAD7 -> 7
            KeyCode.DIGIT8, KeyCode.NUMPAD8 -> 8
            KeyCode.DIGIT9, KeyCode.NUMPAD9 -> 9
            KeyCode.A -> 0xA
            KeyCode.B -> 0xB
            KeyCode.C -> 0xC
            KeyCode.D -> 0xD
            KeyCode.E -> 0xE
            KeyCode.F -> 0xF
            else -> null
        }

        const val ROWS = 0x10000 / 16

        const val REFRESH_INTERVAL_MS = 100.0

        const val FADE_TICKS = 5

        const val SCENE_WIDTH = 620.0

        const val SCENE_HEIGHT = 600.0

        fun regionForAddress(address: Int): MemoryRegion = when {
            address < 0 -> MemoryRegion.CART
            address < 0x2000 -> MemoryRegion.RAM
            address < 0x4000 -> MemoryRegion.PPU
            address < 0x4020 -> MemoryRegion.APU_IO
            else -> MemoryRegion.CART
        }

        fun regionColor(region: MemoryRegion): Triple<Int, Int, Int> = when (region) {
            MemoryRegion.RAM -> RAM_GUTTER_COLOR
            MemoryRegion.PPU -> PPU_GUTTER_COLOR
            MemoryRegion.APU_IO -> APU_GUTTER_COLOR
            MemoryRegion.CART -> CART_GUTTER_COLOR
        }

        fun formatAsciiColumn(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size)
            for (b in bytes) {
                val unsigned = b.toUnsignedInt()
                sb.append(if (unsigned in 0x20..0x7E) unsigned.toChar() else '.')
            }
            return sb.toString()
        }

        fun parseAddress(text: String): Int? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            val withoutDollar = if (trimmed.startsWith('$')) trimmed.substring(1) else trimmed
            if (withoutDollar.isEmpty()) return null
            if (withoutDollar.length > 4) return null
            return try {
                val value = withoutDollar.toLong(16)
                if (value in 0..0xFFFF) value.toInt() else null
            } catch (e: NumberFormatException) {
                null
            }
        }

        fun formatRow(rowIndex: Int, peek: (Int) -> Byte): String {
            val base = rowIndex * 16
            val sb = StringBuilder()
            sb.append(String.format("%04X", base)).append("  ")
            val bytes = ByteArray(16)
            for (i in 0 until 16) {
                val b = peek(base + i)
                bytes[i] = b
                sb.append(String.format("%02X", b.toUnsignedInt()))
                if (i != 15) sb.append(' ')
            }
            sb.append(" ").append(formatAsciiColumn(bytes))
            return sb.toString()
        }

        fun renderRow(
            rowIndex: Int,
            peek: (Int) -> Byte,
            directionAt: (Int) -> Direction,
            ageAt: (Int) -> Int,
            font: Font,
            selectedAddress: Int?,
            pendingNibble: Int?,
            onByteClick: (Int) -> Unit,
        ): Node {
            val base = rowIndex * 16
            val row = HBox().apply {
                alignment = Pos.CENTER_LEFT
            }
            val rowBytes = ByteArray(16) { i -> peek(base + i) }

            val region = regionForAddress(base)
            val (rr, rg, rb) = regionColor(region)
            row.children.add(StackPane().apply {
                alignment = Pos.CENTER
                this.style = "-fx-background-color: rgb($rr, $rg, $rb);" +
                    "-fx-background-radius: 2;"
                children.add(Text(String.format("%04X", base)).apply { this.font = font })
            })
            row.children.add(Text(" ").apply { this.font = font })
            row.children.add(Text(" ").apply { this.font = font })

            for (i in 0 until 16) {
                val addr = base + i
                val selected = addr == selectedAddress

                val label = if (selected && pendingNibble != null) {
                    String.format("%X_", pendingNibble)
                } else {
                    String.format("%02X", rowBytes[i].toUnsignedInt())
                }
                val byteText = Text(label).apply { this.font = font }

                val age = ageAt(addr)
                val fadeFill: String? = if (age > 0) {
                    val (r, g, b) = when (directionAt(addr)) {
                        Direction.UP -> UP_COLOR
                        Direction.DOWN -> DOWN_COLOR
                        Direction.UNCHANGED -> DEFAULT_COLOR
                    }
                    val alpha = (age.toDouble() / FADE_TICKS) * 0.5
                    "rgba($r, $g, $b, $alpha)"
                } else null

                val node: Node = if (fadeFill != null || selected) {
                    val style = if (selected) {
                        val (r, g, b) = SELECT_COLOR
                        val inner = fadeFill ?: "transparent"
                        "-fx-background-color: rgb($r, $g, $b), $inner;" +
                            "-fx-background-insets: 0, 1;" +
                            "-fx-background-radius: 2, 1;"
                    } else {
                        "-fx-background-color: $fadeFill;" +
                            "-fx-background-radius: 2;"
                    }
                    StackPane().apply {
                        alignment = Pos.CENTER
                        this.style = style
                        children.add(byteText)
                    }
                } else {
                    byteText
                }

                node.onMouseClicked = EventHandler<MouseEvent> { onByteClick(addr) }
                row.children.add(node)

                if (i != 15) {
                    row.children.add(Text(" ").apply { this.font = font })
                }
            }
            row.children.add(Text(" ").apply { this.font = font })
            row.children.add(Text(formatAsciiColumn(rowBytes)).apply { this.font = font })
            return row
        }

        private val UP_COLOR = Triple(46, 204, 64)
        private val DOWN_COLOR = Triple(52, 152, 219)
        private val DEFAULT_COLOR = Triple(0, 0, 0)

        private val SELECT_COLOR = Triple(255, 193, 7)

        private val RAM_GUTTER_COLOR = Triple(220, 235, 250)
        private val PPU_GUTTER_COLOR = Triple(215, 240, 215)
        private val APU_GUTTER_COLOR = Triple(255, 240, 210)
        private val CART_GUTTER_COLOR = Triple(230, 230, 230)
    }
}
