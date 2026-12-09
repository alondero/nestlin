package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.session.BootPlacardEvent
import com.github.alondero.nestlin.session.RaBootPlacardController
import com.github.alondero.nestlin.session.RaImageCache
import com.github.alondero.nestlin.session.RaSignInState
import javafx.application.Platform
import javafx.scene.control.Label
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.scene.text.Font
import javafx.scene.text.FontWeight
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicReference

class RaBootPlacard(
    private val controller: RaBootPlacardController,
    private val signInState: () -> RaSignInState,
    private val imageCache: RaImageCache = RaImageCache(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val placardDurationMillis: Long = 3_000L

    private val subtleDurationMillis: Long = 2_500L

    private val pane: StackPane = StackPane().apply {
        isPickOnBounds = false
        isMouseTransparent = true
        style = "-fx-background-color: transparent;"
    }

    private val currentNode: AtomicReference<javafx.scene.Node?> = AtomicReference(null)

    private var inFlightBadge: CompletableFuture<BufferedImage?>? = null

    fun install() {
        controller.addListener { event ->
            if (event.generation != controller.generation) return@addListener
            if (Platform.isFxApplicationThread()) {
                applyEvent(event)
            } else {
                Platform.runLater { applyEvent(event) }
            }
        }
    }

    private fun applyEvent(event: BootPlacardEvent) {
        when (event) {
            is BootPlacardEvent.Idle, is BootPlacardEvent.SignedOut -> {
                hideNow()
            }
            is BootPlacardEvent.ServiceUnavailable -> {
                showSubtle("RetroAchievements unavailable — playing without achievements")
                scheduleHide(subtleDurationMillis)
            }
            is BootPlacardEvent.Recognized -> {
                val summary = event.summary
                val unlocked = summary.numUnlockedAchievements
                val total = summary.numCoreAchievements
                val earned = summary.pointsUnlocked
                val max = summary.pointsCore
                val badge = event.badgeImage
                if (badge != null) {
                    showRecognized(badge, summary.title, unlocked, total, earned, max)
                } else {
                    showRecognized(placeholderBadge(), summary.title, unlocked, total, earned, max)
                    fetchBadgeAsync(summary.imageUrl, summary.title, unlocked, total, earned, max)
                }
                scheduleHide(placardDurationMillis)
            }
            is BootPlacardEvent.RecognizedNoCore -> {
                val title = event.summary.title
                showSubtle("$title has no core achievements")
                scheduleHide(subtleDurationMillis)
            }
            is BootPlacardEvent.Unrecognized -> {
                showSubtle(
                    "${event.displayName} not recognized on RetroAchievements " +
                        "(possible ROM hack / translation / alternate dump)"
                )
                scheduleHide(subtleDurationMillis)
            }
        }
    }

    private fun fetchBadgeAsync(url: String, title: String, unlocked: Int, total: Int, earned: Int, max: Int) {
        if (url.isBlank()) return
        inFlightBadge?.cancel(false)
        val capturedGen = controller.generation
        val future = imageCache.fetch(url)
        inFlightBadge = future
        future.whenComplete { image, _ ->
            Platform.runLater {
                if (controller.generation != capturedGen) return@runLater
                if (image != null) {
                    showRecognized(image, title, unlocked, total, earned, max)
                    scheduleHide(placardDurationMillis)
                }
            }
        }
    }

    private fun showRecognized(badge: BufferedImage, title: String, unlocked: Int, total: Int, earned: Int, max: Int) {
        val root = HBox(8.0).apply {
            style = "-fx-background-color: rgba(0,0,0,0.85); " +
                "-fx-background-radius: 8; -fx-padding: 8 12 8 12;"
        }
        val badgeNode = ImageView(toFxImage(badge)).apply {
            fitHeight = 48.0
            isPreserveRatio = true
            isSmooth = false
        }
        val text = VBox(2.0).apply {
            val titleLabel = Label(title).apply {
                font = Font.font("System", FontWeight.BOLD, 14.0)
                textFill = Color.WHITE
            }
            val unlockedLabel = Label("Unlocked $unlocked of $total achievements").apply {
                font = Font.font("System", 12.0)
                textFill = Color.LIGHTGRAY
            }
            val earnedLabel = Label("Earned $earned of $max points").apply {
                font = Font.font("System", 12.0)
                textFill = Color.LIGHTGRAY
            }
            children.addAll(titleLabel, unlockedLabel, earnedLabel)
        }
        root.children.addAll(badgeNode, text)
        showNode(root)
    }

    private fun showSubtle(message: String) {
        val root = Label(message).apply {
            font = Font.font("System", 12.0)
            textFill = Color.LIGHTGRAY
            style = "-fx-background-color: rgba(0,0,0,0.75); " +
                "-fx-background-radius: 8; -fx-padding: 6 10 6 10;"
        }
        showNode(root)
    }

    private fun showNode(node: javafx.scene.Node) {
        pane.children.clear()
        pane.children.add(node)
        pane.maxWidth = Region.USE_PREF_SIZE
        StackPane.setAlignment(node, javafx.geometry.Pos.TOP_CENTER)
        StackPane.setMargin(node, javafx.geometry.Insets(16.0, 0.0, 0.0, 0.0))
        currentNode.set(node)
    }

    private fun hideNow() {
        pane.children.clear()
        currentNode.set(null)
    }

    private fun scheduleHide(durationMillis: Long) {
        val hideAt = clock() + durationMillis
        Thread {
            try {
                Thread.sleep(durationMillis)
                Platform.runLater {
                    if (clock() >= hideAt) hideNow()
                }
            } catch (_: InterruptedException) {
            }
        }.apply {
            isDaemon = true
            name = "ra-boot-placard-hide"
        }.start()
    }

    private fun placeholderBadge(): BufferedImage {
        return BufferedImage(48, 48, BufferedImage.TYPE_INT_RGB).apply {
            val g = createGraphics()
            try {
                g.color = java.awt.Color.DARK_GRAY
                g.fillRect(0, 0, 48, 48)
            } finally {
                g.dispose()
            }
        }
    }

    private fun toFxImage(buf: BufferedImage): Image {
        val baos = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(buf, "PNG", baos)
        return Image(ByteArrayInputStream(baos.toByteArray()))
    }

    val node: javafx.scene.Node get() = pane
}
