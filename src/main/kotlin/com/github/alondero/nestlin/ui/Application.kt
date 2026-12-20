package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.EmulatorConfig
import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.ZAPPER_BRIGHTNESS_THRESHOLD
import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.apu.PcmEncoder
import com.github.alondero.nestlin.apu.AudioResampler
import com.github.alondero.nestlin.file.load
import com.github.alondero.nestlin.input.GamepadInput
import com.github.alondero.nestlin.input.InputConfig
import com.github.alondero.nestlin.input.InputDevice
import com.github.alondero.nestlin.movie.Fm2Format
import com.github.alondero.nestlin.movie.Movie
import com.github.alondero.nestlin.movie.MovieLivePlayer
import com.github.alondero.nestlin.movie.MovieLiveRecorder
import com.github.alondero.nestlin.session.GameSessionCoordinator
import com.github.alondero.nestlin.session.GameSessionHooks
import com.github.alondero.nestlin.session.NoOpRetroAchievementsService
import com.github.alondero.nestlin.session.SystemNotification
import com.github.alondero.nestlin.session.UnlockNotification
import com.github.alondero.nestlin.movie.MovieState
import com.github.alondero.nestlin.movie.validateMoviePlayback
import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ppu.RESOLUTION_HEIGHT
import com.github.alondero.nestlin.ppu.RESOLUTION_WIDTH
import javafx.animation.AnimationTimer
import javafx.application.Application
import javafx.application.Platform
import javafx.scene.Scene
import javafx.scene.Group
import javafx.scene.control.Menu
import javafx.scene.control.MenuBar
import javafx.scene.control.MenuItem
import com.github.alondero.nestlin.Region
import javafx.scene.canvas.Canvas
import javafx.scene.image.PixelFormat
import javafx.scene.image.WritableImage
import javafx.scene.image.Image
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.stage.FileChooser
import javafx.stage.Stage
import java.io.IOException
import java.nio.file.Path
import java.nio.file.Paths
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread

private const val BATTERY_FLUSH_INTERVAL_MS = 10_000L

fun main(args: Array<String>) {
    if (args.isNotEmpty() && args[0] == "replay") {
        kotlin.system.exitProcess(com.github.alondero.nestlin.cli.ReplayCli.main(args.drop(1)))
    }
    if (args.isNotEmpty() && args[0] == "bootcheck") {
        kotlin.system.exitProcess(com.github.alondero.nestlin.cli.BootCheckCli.main(args.drop(1)))
    }
    if (args.isNotEmpty() && args[0] == "nra-smoke") {
        kotlin.system.exitProcess(com.github.alondero.nestlin.cli.NativeRaSmokeCli.main(args.drop(1)))
    }
    if (args.isNotEmpty() && args[0] == "ra-bench") {
        kotlin.system.exitProcess(com.github.alondero.nestlin.cli.RaBenchCli.main(args.drop(1)))
    }
    Application.launch(NestlinApplication::class.java, *args)
}

class NestlinApplication : FrameListener, Application() {
    private lateinit var stage: Stage
    private val frameImage = WritableImage(RESOLUTION_WIDTH, RESOLUTION_HEIGHT)
    private val canvas = Canvas((RESOLUTION_WIDTH * 3).toDouble(), (RESOLUTION_HEIGHT * 3).toDouble())
    private val gc = canvas.graphicsContext2D.apply { isImageSmoothing = false }
    private val canvasGroup = Group(canvas)
    private val canvasHolder = StackPane(canvasGroup)
    private var nestlin = Nestlin().also { it.addFrameListener(this) }

    private val raService: com.github.alondero.nestlin.session.RetroAchievementsService by lazy {
        try {
            com.github.alondero.nestlin.session.RetroAchievementsServiceFactory.create()
        } catch (t: Throwable) {
            println("[APP] RetroAchievements service init failed: ${t.javaClass.simpleName}: ${t.message}")
            NoOpRetroAchievementsService
        }
    }

    private val sessionCoordinator: GameSessionCoordinator by lazy {
        nestlin.raProgressCapture = SaveState.ProgressCapture { sessionCoordinator.captureProgress() }
        nestlin.raProgressRestore = SaveState.ProgressRestore { progress -> sessionCoordinator.restoreProgress(progress) }
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = raService,
            hooks = GameSessionHooks(
                onBeforeRomChange = {
                    cancelMovieSession()
                    achievementsControllerLazy.bumpGeneration()
                },
                onAfterRomChange = { _ ->
                    Platform.runLater {
                        toastController.clear()
                        updateTitle()
                        updateSlotMenu()
                        updateDebugMenu()
                        updateEmulationMenu()
                        flashMemoryEditorIfOpen()
                        achievementsControllerLazy.refresh()
                        updateRaAchievementsMenuForViewModel()
                    }
                },
                onServiceCallStart = {  },
                onServiceCallEnd = {  },
            ),
            achievementsController = achievementsControllerLazy,
            onAchievementEvent = { _ ->
                if (achievementsWindowShowing) {
                    Platform.runLater {
                        achievementsControllerLazy.refresh()
                        updateRaAchievementsMenuForViewModel()
                    }
                }
            },
        )
        coord
    }
    private val fastForward = FastForwardController(nestlin.config)

    private val achievementsControllerLazy: com.github.alondero.nestlin.session.RaAchievementsController by lazy {
        com.github.alondero.nestlin.session.RaAchievementsController(
            service = raService,
            signInState = { raSignInManagerRef?.state ?: com.github.alondero.nestlin.session.RaSignInState.SignedOut },
            loadedRomInfo = {
                val rom = nestlin.loadedRom ?: return@RaAchievementsController null
                com.github.alondero.nestlin.session.RaAchievementsController.LoadedRomSnapshot(
                    displayName = rom.gamePak.name,
                    virtualFilename = rom.gamePak.name,
                )
            },
        )
    }
    private val fastForwardIndicator = javafx.scene.text.Text(">>").apply {
        font = javafx.scene.text.Font.font("Monospaced", javafx.scene.text.FontWeight.BOLD, 16.0)
        fill = javafx.scene.paint.Color.web("#FFD700")
        stroke = javafx.scene.paint.Color.BLACK
        strokeWidth = 1.0
        isVisible = false
    }
    private val rewindIndicator = javafx.scene.text.Text("<<").apply {
        font = javafx.scene.text.Font.font("Monospaced", javafx.scene.text.FontWeight.BOLD, 16.0)
        fill = javafx.scene.paint.Color.web("#40E0FF")
        stroke = javafx.scene.paint.Color.BLACK
        strokeWidth = 1.0
        isVisible = false
    }
    private val toastController = ToastController()
    private val toastIndicator = javafx.scene.control.Label("").apply {
        font = javafx.scene.text.Font.font("Monospaced", javafx.scene.text.FontWeight.BOLD, 18.0)
        style = "-fx-background-color: rgba(0, 0, 0, 0.72);" +
                "-fx-background-radius: 14;" +
                "-fx-padding: 6 14 6 14;"
        maxWidth = (RESOLUTION_WIDTH * 2).toDouble()
        isWrapText = true
        textAlignment = javafx.scene.text.TextAlignment.CENTER
        isVisible = false
    }

    private val unlockOverlay = javafx.scene.control.Label("").apply {
        font = javafx.scene.text.Font.font("Monospaced", javafx.scene.text.FontWeight.BOLD, 16.0)
        style = "-fx-background-color: rgba(0, 0, 0, 0.78);" +
                "-fx-background-radius: 14;" +
                "-fx-padding: 8 18 8 18;" +
                "-fx-text-fill: #FFD700;" +
                "-fx-border-color: #FFA500;" +
                "-fx-border-radius: 14;" +
                "-fx-border-width: 2;"
        maxWidth = (RESOLUTION_WIDTH * 2).toDouble()
        isWrapText = true
        textAlignment = javafx.scene.text.TextAlignment.CENTER
        isVisible = false
    }
    private val systemBanner = javafx.scene.control.Label("").apply {
        font = javafx.scene.text.Font.font("Monospaced", javafx.scene.text.FontWeight.NORMAL, 14.0)
        style = "-fx-background-color: rgba(0, 0, 0, 0.78);" +
                "-fx-background-radius: 12;" +
                "-fx-padding: 4 12 4 12;" +
                "-fx-text-fill: #E0E0E0;"
        isWrapText = true
        textAlignment = javafx.scene.text.TextAlignment.CENTER
        isVisible = false
    }

    private var running = false
    private val frameBuffers = RgbFrameBuffer()

    @Volatile private var zapperTriggerDown = false
    @Volatile private var windowFocused = true
    @Volatile private var zapperAim = -1
    @Volatile private var zapperLightSnapshotState = 0
    private var lastPointerCanvasX = -1.0
    private var lastPointerCanvasY = -1.0

    private var zapperActive = false
    private val zapperCrosshair: javafx.scene.Group = buildZapperCrosshair()

    private fun zapperLightSample(): Boolean {
        val aim = zapperAim
        if (aim < 0) return false
        val px = (aim shr 8) and 0xFF
        val py = aim and 0xFF
        return nestlin.ppu.aimBrightness(px, py) > ZAPPER_BRIGHTNESS_THRESHOLD
    }

    private fun updateZapperPointer(canvasX: Double, canvasY: Double) {
        val w = canvas.width
        val h = canvas.height
        val onCanvas = w > 0.0 && h > 0.0 &&
            canvasX >= 0.0 && canvasY >= 0.0 && canvasX < w && canvasY < h
        if (!onCanvas) {
            zapperAim = -1
            lastPointerCanvasX = -1.0
            lastPointerCanvasY = -1.0
            zapperCrosshair.isVisible = false
            return
        }
        val px = ((canvasX / w) * RESOLUTION_WIDTH).toInt().coerceIn(0, RESOLUTION_WIDTH - 1)
        val py = ((canvasY / h) * RESOLUTION_HEIGHT).toInt().coerceIn(0, RESOLUTION_HEIGHT - 1)
        zapperAim = (px shl 8) or py
        lastPointerCanvasX = canvasX
        lastPointerCanvasY = canvasY
        positionZapperCrosshair(canvasX, canvasY)
    }

    private fun buildZapperCrosshair(): javafx.scene.Group {
        val red = javafx.scene.paint.Color.web("#FF3030")
        val c = ZAPPER_CROSSHAIR_CENTER
        fun tick(sx: Double, sy: Double, ex: Double, ey: Double) =
            javafx.scene.shape.Line(sx, sy, ex, ey).apply {
                stroke = red
                strokeWidth = 1.5
            }
        val ring = javafx.scene.shape.Circle(c, c, 7.0).apply {
            fill = javafx.scene.paint.Color.TRANSPARENT
            stroke = red
            strokeWidth = 1.5
        }
        return javafx.scene.Group(
            ring,
            tick(c, c - 11.0, c, c - 5.0),
            tick(c, c + 5.0, c, c + 11.0),
            tick(c - 11.0, c, c - 5.0, c),
            tick(c + 5.0, c, c + 11.0, c),
        ).apply {
            isMouseTransparent = true
            isVisible = false
        }
    }

    private fun positionZapperCrosshair(canvasX: Double, canvasY: Double) {
        if (!zapperActive) {
            zapperCrosshair.isVisible = false
            return
        }
        val b = canvasGroup.boundsInParent
        zapperCrosshair.translateX = b.minX + canvasX - ZAPPER_CROSSHAIR_CENTER
        zapperCrosshair.translateY = b.minY + canvasY - ZAPPER_CROSSHAIR_CENTER
        zapperCrosshair.isVisible = true
    }

    private fun refreshZapperCrosshair() {
        if (!zapperActive || lastPointerCanvasX < 0.0) return
        positionZapperCrosshair(lastPointerCanvasX, lastPointerCanvasY)
    }

    private fun updateZapperActive() {
        zapperActive = inputConfig.ports.port1 == InputDevice.DeviceType.ZAPPER ||
            inputConfig.ports.port2 == InputDevice.DeviceType.ZAPPER
        canvas.cursor = if (zapperActive) javafx.scene.Cursor.NONE else javafx.scene.Cursor.DEFAULT
        if (!zapperActive) zapperCrosshair.isVisible = false
    }

    private var displayConfig = DisplayConfig.load()
    private val scaleMenuItems = mutableMapOf<ScaleMode, javafx.scene.control.RadioMenuItem>()
    private val slotMenuItems = mutableMapOf<Int, javafx.scene.control.MenuItem>()

    private var windowedWidth: Double = 0.0
    private var windowedHeight: Double = 0.0

    private val mouseNearTopProperty = javafx.beans.property.SimpleBooleanProperty(false)

    private var emulationThread: Thread? = null

    private var audioLine: SourceDataLine? = null
    private var audioEnabled = true
    private var audioThread: Thread? = null

    private val screenshotManager = ScreenshotManager(Paths.get("screenshots"))

    private val saveStateSlotManager by lazy {
        SaveStateSlotManager(nestlin, Paths.get("savestates"))
    }

    private var screenshotIntervalSeconds: Int = 0
    private var screenshotDurationSeconds: Int = 0
    private var screenshotElapsedSeconds: Int = 0
    private var screenshotTimer: java.util.Timer? = null

    private var batteryFlushTimer: java.util.Timer? = null

    private var inputConfig = InputConfig.load()
    private lateinit var gamepadInput: GamepadInput

    private var controllerConfigWindow: ControllerConfigWindow? = null

    private var pauseMenuItem: javafx.scene.control.CheckMenuItem? = null

    private val recentRomsMenu = Menu("Load Recent")

    private var memoryEditorMenuItem: MenuItem? = null
    private var memoryEditorWindow: MemoryEditorWindow? = null
    private var cheatsMenuItem: MenuItem? = null

    private var raStatusLabelRef: javafx.scene.control.Label? = null

    private var raSignInItem: javafx.scene.control.MenuItem? = null
    private var raProfileItem: javafx.scene.control.MenuItem? = null
    private var raSignOutItem: javafx.scene.control.MenuItem? = null
    private var raSignInManagerRef: com.github.alondero.nestlin.session.RaSignInManager? = null
    private var raSignInListenerToken: com.github.alondero.nestlin.session.RaSignInManager.ListenerToken? = null
    private var raProfileWindow: RaProfileWindow? = null

    private var raAchievementsController: com.github.alondero.nestlin.session.RaAchievementsController? = null
    private var raAchievementsItem: javafx.scene.control.MenuItem? = null
    private var raAchievementsWindow: RaAchievementsWindow? = null

    @Volatile
    private var achievementsWindowShowing: Boolean = false

    @Volatile
    private var movieState: MovieState = MovieState.NONE
    private var liveRecorder: MovieLiveRecorder? = null
    private var livePlayer: MovieLivePlayer? = null
    private var activeMoviePath: java.nio.file.Path? = null
    private val movieIndicator = javafx.scene.text.Text("").apply {
        font = javafx.scene.text.Font.font("Monospaced", javafx.scene.text.FontWeight.BOLD, 16.0)
        fill = javafx.scene.paint.Color.web("#FF4040")
        stroke = javafx.scene.paint.Color.BLACK
        strokeWidth = 1.0
        isVisible = false
    }
    private var movieIndicatorText: String = ""

    override fun start(stage: Stage) {
        this.stage = stage
        stage.apply {
            title = "Nestlin"

            try {
                val iconStream = NestlinApplication::class.java.getResourceAsStream("/images/app-icon.png")
                if (iconStream != null) {
                    val iconImage = Image(iconStream)
                    icons.add(iconImage)
                    iconStream.close()
                }
            } catch (e: Exception) {
                println("[APP] Warning: Could not load application icon: ${e.message}")
            }

            val menuBar = javafx.scene.control.MenuBar()

            val fileMenu = Menu("File")

            val loadGameItem = MenuItem("Load Game...")
            loadGameItem.setOnAction { handleLoadGame() }

            val hardResetItem = MenuItem("Hard Reset Game")
            hardResetItem.setOnAction { handleHardReset() }

            val saveStateItem = MenuItem("Save State...")
            saveStateItem.setOnAction { handleSaveState() }

            val loadStateItem = MenuItem("Load State...")
            loadStateItem.setOnAction { handleLoadState() }

            val exitItem = MenuItem("Exit")
            exitItem.setOnAction { handleExit() }

            val slotMenu = Menu("Save State")
            slotMenuItems.clear()
            for (n in 1..9) {
                val item = MenuItem("Slot $n (empty)")
                item.accelerator = javafx.scene.input.KeyCombination.keyCombination("F$n")
                item.setOnAction { handleSlotLoad(n) }
                slotMenuItems[n] = item
                slotMenu.items.add(item)
            }
            slotMenu.items.addAll(
                javafx.scene.control.SeparatorMenuItem(),
                saveStateItem,
                loadStateItem
            )

            fileMenu.items.addAll(
                loadGameItem,
                recentRomsMenu,
                hardResetItem,
                slotMenu,
                exitItem
            )
            menuBar.menus.add(fileMenu)
            updateRecentMenu(EmulatorConfig.getRecentRoms())
            updateSlotMenu()

            val settingsMenu = javafx.scene.control.Menu("Settings")

            val throttleMenuItem = javafx.scene.control.CheckMenuItem("Speed Throttling (60 FPS)")
            throttleMenuItem.isSelected = nestlin.config.speedThrottlingEnabled
            throttleMenuItem.setOnAction {
                nestlin.config.speedThrottlingEnabled = throttleMenuItem.isSelected
                println("[APP] Speed throttling ${if (throttleMenuItem.isSelected) "enabled" else "disabled"}")
            }

            val scaleMenu = javafx.scene.control.Menu("Scale")
            val scaleGroup = javafx.scene.control.ToggleGroup()
            for (mode in ScaleMode.entries) {
                val item = javafx.scene.control.RadioMenuItem(mode.label())
                item.toggleGroup = scaleGroup
                item.isSelected = displayConfig.scale == mode
                item.setOnAction {
                    setScaleMode(mode)
                }
                scaleMenu.items.add(item)
                scaleMenuItems[mode] = item
            }

            val fullscreenItem = javafx.scene.control.CheckMenuItem("Fullscreen")
            fullscreenItem.isSelected = displayConfig.fullscreen
            fullscreenItem.accelerator = javafx.scene.input.KeyCombination.keyCombination("F11")
            fullscreenItem.setOnAction { setFullscreen(fullscreenItem.isSelected) }

            val configureControlsItem = MenuItem("Configure Controls...")
            configureControlsItem.setOnAction { handleOpenControllerConfig() }

            settingsMenu.items.addAll(
                throttleMenuItem, scaleMenu, fullscreenItem,
                javafx.scene.control.SeparatorMenuItem(), configureControlsItem,
            )
            menuBar.menus.add(settingsMenu)

            val emulationMenu = javafx.scene.control.Menu("Emulation")

            val pauseItem = javafx.scene.control.CheckMenuItem("Pause")
            pauseItem.isSelected = nestlin.config.paused
            pauseItem.accelerator = javafx.scene.input.KeyCombination.keyCombination("Ctrl+P")
            pauseItem.setOnAction {
                nestlin.config.paused = pauseItem.isSelected
                updateTitle()
                println("[APP] Emulation ${if (nestlin.config.paused) "paused" else "resumed"}")
            }
            pauseMenuItem = pauseItem

            val cheatsItem = MenuItem("Cheats...")
            cheatsItem.isDisable = nestlin.loadedRom == null
            cheatsItem.setOnAction { handleCheats() }
            cheatsMenuItem = cheatsItem
            emulationMenu.items.addAll(pauseItem, cheatsItem)
            emulationMenu.setOnShowing { updateEmulationMenu() }
            menuBar.menus.add(emulationMenu)

            val movieMenu = javafx.scene.control.Menu("Movie")
            val startRecordItem = MenuItem("Start Recording From Current State")
            startRecordItem.accelerator = javafx.scene.input.KeyCombination.keyCombination("Ctrl+Shift+R")
            startRecordItem.setOnAction { handleStartRecording(anchorCurrentState = true) }
            val startPowerOnRecordItem = MenuItem("Start Recording From Power-On")
            startPowerOnRecordItem.setOnAction { handleStartRecording(anchorCurrentState = false) }
            val playMovieItem = MenuItem("Play Movie...")
            playMovieItem.accelerator = javafx.scene.input.KeyCombination.keyCombination("Ctrl+Shift+P")
            playMovieItem.setOnAction { handlePlayMovie() }
            val stopMovieItem = MenuItem("Stop Movie")
            stopMovieItem.accelerator = javafx.scene.input.KeyCombination.keyCombination("Esc")
            stopMovieItem.setOnAction { handleStopMovie() }
            movieMenu.items.addAll(startRecordItem, startPowerOnRecordItem, playMovieItem, stopMovieItem)
            menuBar.menus.add(movieMenu)

            val debugMenu = javafx.scene.control.Menu("Debug")
            val memoryEditorItem = MenuItem("Memory Editor")
            memoryEditorItem.accelerator = javafx.scene.input.KeyCombination.keyCombination("Ctrl+M")
            memoryEditorItem.setOnAction { handleOpenMemoryEditor() }
            memoryEditorItem.isDisable = nestlin.loadedRom == null
            memoryEditorMenuItem = memoryEditorItem
            debugMenu.items.add(memoryEditorItem)
            menuBar.menus.add(debugMenu)

            val retroAchievementsMenu = javafx.scene.control.Menu("RetroAchievements")
            val raStatusLabel = javafx.scene.control.Label("Status: checking…")
            raStatusLabel.tooltip = javafx.scene.control.Tooltip("Native library availability unknown.")
            val raStatusItem = javafx.scene.control.CustomMenuItem(raStatusLabel)
            raStatusItem.isDisable = true
            raStatusItem.hideOnClickProperty().set(false)
            raStatusLabelRef = raStatusLabel

            val raSignInMenuItem = javafx.scene.control.MenuItem("Sign In...")
            raSignInMenuItem.setOnAction { handleRaSignIn() }
            raSignInItem = raSignInMenuItem

            val raProfileMenuItem = javafx.scene.control.MenuItem("View Profile...")
            raProfileMenuItem.setOnAction { handleRaViewProfile() }
            raProfileMenuItem.isDisable = true
            raProfileItem = raProfileMenuItem

            val raSignOutMenuItem = javafx.scene.control.MenuItem("Sign Out")
            raSignOutMenuItem.setOnAction { handleRaSignOut() }
            raSignOutMenuItem.isDisable = true
            raSignOutItem = raSignOutMenuItem

            val raAchievementsMenuItem = javafx.scene.control.MenuItem("Current Game Achievements...")
            raAchievementsMenuItem.setOnAction { handleRaViewAchievements() }
            raAchievementsMenuItem.isDisable = true
            raAchievementsItem = raAchievementsMenuItem

            retroAchievementsMenu.items.addAll(
                raStatusItem,
                javafx.scene.control.SeparatorMenuItem(),
                raSignInMenuItem,
                raProfileMenuItem,
                raSignOutMenuItem,
                javafx.scene.control.SeparatorMenuItem(),
                raAchievementsMenuItem,
            )
            menuBar.menus.add(retroAchievementsMenu)
            updateRetroAchievementsStatus()
            initializeRaSignInManager()

            val root = VBox()
            root.children.addAll(menuBar, canvasHolder)
            VBox.setVgrow(canvasHolder, javafx.scene.layout.Priority.ALWAYS)

            canvasHolder.children.add(fastForwardIndicator)
            StackPane.setAlignment(fastForwardIndicator, javafx.geometry.Pos.TOP_RIGHT)
            StackPane.setMargin(fastForwardIndicator, javafx.geometry.Insets(4.0, 6.0, 0.0, 0.0))

            canvasHolder.children.add(rewindIndicator)
            StackPane.setAlignment(rewindIndicator, javafx.geometry.Pos.TOP_CENTER)
            StackPane.setMargin(rewindIndicator, javafx.geometry.Insets(4.0, 0.0, 0.0, 0.0))

            canvasHolder.children.add(movieIndicator)
            StackPane.setAlignment(movieIndicator, javafx.geometry.Pos.TOP_LEFT)
            StackPane.setMargin(movieIndicator, javafx.geometry.Insets(4.0, 6.0, 0.0, 0.0))

            canvasHolder.children.add(toastIndicator)
            StackPane.setAlignment(toastIndicator, javafx.geometry.Pos.BOTTOM_CENTER)
            StackPane.setMargin(toastIndicator, javafx.geometry.Insets(0.0, 0.0, 28.0, 0.0))

            canvasHolder.children.add(unlockOverlay)
            StackPane.setAlignment(unlockOverlay, javafx.geometry.Pos.TOP_RIGHT)
            StackPane.setMargin(unlockOverlay, javafx.geometry.Insets(28.0, 28.0, 0.0, 0.0))
            canvasHolder.children.add(systemBanner)
            StackPane.setAlignment(systemBanner, javafx.geometry.Pos.TOP_CENTER)
            StackPane.setMargin(systemBanner, javafx.geometry.Insets(28.0, 0.0, 0.0, 0.0))

            canvasHolder.style = "-fx-background-color: black;"
            canvasHolder.minWidth = 0.0
            canvasHolder.minHeight = 0.0

            scene = Scene(root)
            scene.fill = javafx.scene.paint.Color.BLACK

            applyScale(displayConfig.scale)
            isFullScreen = displayConfig.fullscreen
            fullScreenExitHint = ""
            fullScreenExitKeyCombination = javafx.scene.input.KeyCombination.NO_MATCH

            val anyMenuShowing = javafx.beans.binding.Bindings.createBooleanBinding(
                { menuBar.menus.any { it.isShowing } },
                *menuBar.menus.map { it.showingProperty() }.toTypedArray()
            )
            val menuRevealed = fullScreenProperty().not()
                .or(mouseNearTopProperty)
                .or(anyMenuShowing)
            menuBar.visibleProperty().bind(menuRevealed)
            menuBar.managedProperty().bind(menuRevealed)

            scene.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_MOVED) { e ->
                mouseNearTopProperty.set(stage.isFullScreen && e.sceneY < 4.0)
            }

            fullScreenProperty().addListener { _, wasFs, nowFs ->
                if (nowFs && !wasFs) {
                    if (width > 0) windowedWidth = width
                    if (height > 0) windowedHeight = height
                } else if (wasFs && !nowFs && windowedWidth > 0) {
                    width = windowedWidth
                    height = windowedHeight
                }
                if (displayConfig.fullscreen != nowFs) {
                    displayConfig = displayConfig.copy(fullscreen = nowFs)
                    DisplayConfig.save(displayConfig)
                }
                fullscreenItem.isSelected = nowFs
                if (!nowFs) mouseNearTopProperty.set(false)
            }

            canvas.setOnMousePressed { e ->
                updateZapperPointer(e.x, e.y)
                if (e.button == javafx.scene.input.MouseButton.PRIMARY) zapperTriggerDown = true
            }
            canvas.setOnMouseReleased { e ->
                if (e.button == javafx.scene.input.MouseButton.PRIMARY) zapperTriggerDown = false
            }
            canvas.setOnMouseMoved { e -> updateZapperPointer(e.x, e.y) }
            canvas.setOnMouseDragged { e -> updateZapperPointer(e.x, e.y) }
            canvas.setOnMouseExited {
                zapperAim = -1
                lastPointerCanvasX = -1.0
                lastPointerCanvasY = -1.0
                zapperCrosshair.isVisible = false
            }
            canvasHolder.children.add(zapperCrosshair)
            StackPane.setAlignment(zapperCrosshair, javafx.geometry.Pos.TOP_LEFT)
            canvasGroup.boundsInParentProperty().addListener { _, _, _ -> refreshZapperCrosshair() }
            stage.focusedProperty().addListener { _, _, focused ->
                windowFocused = focused
                if (!focused) zapperTriggerDown = false
            }
            nestlin.memory.setZapperProviders(
                trigger = { zapperTriggerDown && windowFocused },
                light = { zapperLightSample() },
                lightSnapshot = { zapperSnapshotLight(zapperLightSnapshotState, zapperAim) },
            )
            nestlin.memory.setPortType(0, inputConfig.ports.port1)
            nestlin.memory.setPortType(1, inputConfig.ports.port2)
            updateZapperActive()

            scene.setOnKeyPressed { event ->
                when {
                    event.code == javafx.scene.input.KeyCode.T && event.isControlDown -> {
                        nestlin.config.speedThrottlingEnabled = !nestlin.config.speedThrottlingEnabled
                        throttleMenuItem.isSelected = nestlin.config.speedThrottlingEnabled
                        println("[APP] Speed throttling ${if (nestlin.config.speedThrottlingEnabled) "enabled" else "disabled"}")
                        event.consume()
                    }
                    event.code == javafx.scene.input.KeyCode.P
                        && event.isControlDown && !event.isShiftDown -> {
                        nestlin.config.paused = !nestlin.config.paused
                        pauseMenuItem?.isSelected = nestlin.config.paused
                        updateTitle()
                        println("[APP] Emulation ${if (nestlin.config.paused) "paused" else "resumed"}")
                        event.consume()
                    }
                    event.code == javafx.scene.input.KeyCode.R
                        && event.isControlDown && event.isShiftDown -> {
                        if (movieState == MovieState.RECORDING) {
                            handleStopMovie()
                        } else if (movieState == MovieState.NONE) {
                            handleStartRecording()
                        }
                        event.consume()
                    }
                    event.code == javafx.scene.input.KeyCode.P
                        && event.isControlDown && event.isShiftDown -> {
                        if (movieState == MovieState.NONE) {
                            handlePlayMovie()
                        }
                        event.consume()
                    }
                    event.code == javafx.scene.input.KeyCode.ESCAPE -> {
                        if (movieState != MovieState.NONE) {
                            handleStopMovie()
                            event.consume()
                        }
                    }
                    isSlotKey(event.code) && !event.isControlDown && !event.isAltDown -> {
                        val slot = slotNumberFromKey(event.code)
                        if (event.isShiftDown) handleSlotSave(slot) else handleSlotLoad(slot)
                        event.consume()
                    }
                    event.code == javafx.scene.input.KeyCode.BACK_SPACE -> {
                        nestlin.setRewindActive(true)
                        event.consume()
                    }
                    else -> handleInput(event.code, true)
                }
            }
            scene.setOnKeyReleased { event ->
                if (event.code == javafx.scene.input.KeyCode.BACK_SPACE) {
                    nestlin.setRewindActive(false)
                    event.consume()
                } else {
                    handleInput(event.code, false)
                }
            }

            scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED) { event ->
                if (event.code == javafx.scene.input.KeyCode.TAB) {
                    fastForward.engage()
                    event.consume()
                }
            }
            scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_RELEASED) { event ->
                if (event.code == javafx.scene.input.KeyCode.TAB) {
                    fastForward.release()
                    event.consume()
                }
            }

            focusedProperty().addListener { _, _, focused ->
                if (!focused) {
                    fastForward.release()
                    nestlin.setRewindActive(false)
                }
            }

            setOnCloseRequest { handleExit() }

            show()
        }

        startBatteryFlushTimer()

        gamepadInput = GamepadInput(
            listOf(nestlin.getController1(), nestlin.getController2()),
            inputConfig.gamepad,
        )
        gamepadInput.initialize()

        InputConfig.createDefaultIfMissing()

        val pixelWriter = frameImage.pixelWriter
        val pixelFormat = PixelFormat.getByteRgbInstance()
        var hasDrawnFrame = false
        var lastDrawnWidth = Double.NaN
        var lastDrawnHeight = Double.NaN

        object: AnimationTimer() {
            override fun handle(now: Long) {
                gamepadInput.poll()

                var uploaded = frameBuffers.consumeLatestIfNew { rgb ->
                    pixelWriter.setPixels(0, 0, RESOLUTION_WIDTH, RESOLUTION_HEIGHT, pixelFormat, rgb, 0, RESOLUTION_WIDTH * 3)
                } != 0L
                if (!hasDrawnFrame && !uploaded) {
                    val initialFrame = frameBuffers.snapshotLatest()
                    pixelWriter.setPixels(0, 0, RESOLUTION_WIDTH, RESOLUTION_HEIGHT, pixelFormat, initialFrame, 0, RESOLUTION_WIDTH * 3)
                    uploaded = true
                }
                val width = canvas.width
                val height = canvas.height
                if (!hasDrawnFrame || uploaded || width != lastDrawnWidth || height != lastDrawnHeight) {
                    gc.drawImage(frameImage, 0.0, 0.0, width, height)
                    hasDrawnFrame = true
                    lastDrawnWidth = width
                    lastDrawnHeight = height
                }

                if (fastForwardIndicator.isVisible != fastForward.active) {
                    fastForwardIndicator.isVisible = fastForward.active
                }
                val rewinding = nestlin.isRewinding()
                if (rewindIndicator.isVisible != rewinding) {
                    rewindIndicator.isVisible = rewinding
                }
                refreshMovieIndicator()

                refreshToastIndicator(System.currentTimeMillis())

                refreshUnlockOverlay(System.currentTimeMillis())
            }

        }.start()

        running = true

        if (!parameters.named["no-audio"].isNullOrEmpty()) {
            audioEnabled = false
            println("[APP] Audio disabled")
        }

        initAudio()

        fun getNamedParam(name: String): String? {
            val index = parameters.unnamed.indexOf(name)
            return if (index >= 0 && index + 1 < parameters.unnamed.size) {
                parameters.unnamed[index + 1]
            } else null
        }
        val intervalStr = getNamedParam("--screenshot-interval") ?: parameters.named["screenshot-interval"]
        val durationStr = getNamedParam("--screenshot-duration") ?: parameters.named["screenshot-duration"]
        if (intervalStr != null && durationStr != null) {
            screenshotIntervalSeconds = intervalStr.toIntOrNull() ?: 0
            screenshotDurationSeconds = durationStr.toIntOrNull() ?: 15
            if (screenshotIntervalSeconds > 0 && screenshotDurationSeconds > 0) {
                println("[APP] Automated screenshot mode: every ${screenshotIntervalSeconds}s for ${screenshotDurationSeconds}s")
                screenshotTimer = java.util.Timer(true)
                screenshotTimer?.scheduleAtFixedRate(object : java.util.TimerTask() {
                    private var nextCapture = 5
                    override fun run() {
                        if (nextCapture >= screenshotDurationSeconds) {
                            println("[APP] Screenshot duration reached (${nextCapture}s >= ${screenshotDurationSeconds}s), shutting down...")
                            Platform.runLater {
                                handleExit()
                            }
                            cancel()
                        } else {
                            println("[APP] Capturing screenshot at elapsed=${nextCapture}s...")
                            captureScreenshot()
                            nextCapture += screenshotIntervalSeconds
                        }
                    }
                }, screenshotIntervalSeconds * 1000L, screenshotIntervalSeconds * 1000L)
            }
        }

        thread {
            with(nestlin) {
                println("[APP] Parameters: named=${parameters.named}, unnamed=${parameters.unnamed}")
                val nonFlagParams = parameters.unnamed.filter { !it.startsWith("--") }
                val debugEnabled = !parameters.named["debug"].isNullOrEmpty() ||
                        parameters.unnamed.any { it.startsWith("--debug") }
                if (debugEnabled) enableLogging()
                parameters.named["region"]?.lowercase()?.let {
                    nestlin.config.regionOverride = when (it) {
                        "pal" -> Region.PAL
                        "ntsc" -> Region.NTSC
                        else -> null
                    }
                }
                val romPathArg = nonFlagParams.firstOrNull()
                if (romPathArg != null) {
                    val romPath = Paths.get(romPathArg)
                    sessionCoordinator.loadRom(romPath)
                }
                Platform.runLater {
                    updateTitle()
                    updateSlotMenu()
                    updateDebugMenu()
                    updateEmulationMenu()
                }
                startEmulation()
            }
        }.also { emulationThread = it }
    }

    private fun stopEmulation() {
        nestlin.stop()
        emulationThread?.join()
        emulationThread = null
    }

    private fun startEmulation() {
        emulationThread = thread {
            nestlin.start()
        }
    }

    private fun startBatteryFlushTimer() {
        batteryFlushTimer = java.util.Timer("nestlin-sram-flush", true)
        batteryFlushTimer?.scheduleAtFixedRate(object : java.util.TimerTask() {
            override fun run() {
                val rom = nestlin.loadedRom?.sourcePath ?: return
                try {
                    nestlin.flushBatteryRamIfDirty(rom)
                } catch (e: Exception) {
                    System.err.println("[SRAM] Periodic flush failed: ${e.message}")
                }
            }
        }, BATTERY_FLUSH_INTERVAL_MS, BATTERY_FLUSH_INTERVAL_MS)
    }

    private fun startScreenshotTimer() {
        screenshotTimer = java.util.Timer(true)
        screenshotTimer?.scheduleAtFixedRate(object : java.util.TimerTask() {
            override fun run() {
                if (screenshotElapsedSeconds >= screenshotDurationSeconds) {
                    println("[APP] Screenshot duration reached (${screenshotElapsedSeconds}s >= ${screenshotDurationSeconds}s), shutting down...")
                    Platform.runLater {
                        handleExit()
                    }
                    cancel()
                } else {
                    println("[APP] Capturing screenshot at elapsed=${screenshotElapsedSeconds}s...")
                    captureScreenshot()
                    screenshotElapsedSeconds += screenshotIntervalSeconds
                }
            }
        }, screenshotIntervalSeconds * 1000L, screenshotIntervalSeconds * 1000L)
    }

    private fun handleLoadGame() {
        val chooser = FileChooser()
        chooser.title = "Load NES ROM"
        chooser.extensionFilters.addAll(
            FileChooser.ExtensionFilter("NES ROMs (*.nes)", "*.nes"),
            FileChooser.ExtensionFilter("7z Archives (*.7z)", "*.7z"),
            FileChooser.ExtensionFilter("All Files", "*.*")
        )
        val file = chooser.showOpenDialog(stage)
        if (file != null) {
            val romPath = file.toPath()
            stopEmulation()
            sessionCoordinator.loadRom(romPath)
            clearPauseState()
            startEmulation()
            EmulatorConfig.addRecentRom(romPath)
            updateRecentMenu(EmulatorConfig.getRecentRoms())
        }
    }

    private fun clearPauseState() {
        nestlin.config.paused = false
        pauseMenuItem?.isSelected = false
    }

    private fun handleOpenControllerConfig() {
        val existing = controllerConfigWindow
        if (existing != null) {
            existing.show()
            return
        }
        val window = ControllerConfigWindow(
            loadConfig = { inputConfig },
            applyAndSave = { cfg -> applyInputConfig(cfg) },
            gamepad = if (::gamepadInput.isInitialized) gamepadInput else null,
        )
        controllerConfigWindow = window
        window.stage.showingProperty().addListener { _, _, showing ->
            if (!showing) controllerConfigWindow = null
        }
        window.show()
    }

    private fun applyInputConfig(cfg: InputConfig) {
        InputConfig.save(cfg)
        inputConfig = cfg
        if (::gamepadInput.isInitialized) {
            gamepadInput.updateConfig(cfg.gamepad)
        }
        nestlin.memory.setPortType(0, cfg.ports.port1)
        nestlin.memory.setPortType(1, cfg.ports.port2)
        updateZapperActive()
        println("[APP] Applied new controller configuration")
    }

    private fun handleOpenMemoryEditor() {
        if (nestlin.loadedRom == null) return
        val existing = memoryEditorWindow
        if (existing != null) {
            existing.show()
            return
        }
        val window = MemoryEditorWindow(
            peek = { addr -> nestlin.peekMemory(addr) },
            poke = { addr, value -> nestlin.pokeMemory(addr, value) },
        )
        memoryEditorWindow = window
        window.stage.showingProperty().addListener { _, _, showing ->
            if (!showing) memoryEditorWindow = null
        }
        window.show()
    }

    private fun flashMemoryEditorIfOpen() {
        memoryEditorWindow?.markAllChanged()
    }

    private fun updateDebugMenu() {
        memoryEditorMenuItem?.isDisable = nestlin.loadedRom == null
    }

    private fun updateEmulationMenu() {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater { updateEmulationMenu() }
            return
        }
        cheatsMenuItem?.isDisable = nestlin.loadedRom == null || movieState != MovieState.NONE
    }

    private fun handleCheats() {
        if (nestlin.loadedRom == null || movieState != MovieState.NONE) return
        performWithEmulationPaused {
            CheatsDialog(stage, nestlin.cheats).showAndWait().ifPresent { cheats ->
                nestlin.setCheats(cheats)
                showToast("${cheats.count { it.enabled }} cheats enabled")
            }
        }
    }

    private fun updateRetroAchievementsStatus() {
        val label = raStatusLabelRef ?: return
        val available = com.github.alondero.nestlin.session.RetroAchievementsServiceFactory.isNativeLibraryAvailable()
        if (available) {
            val version = com.github.alondero.nestlin.session.RetroAchievementsServiceFactory.rcheevosVersion() ?: "unknown"
            label.text = "Status: native library available (rcheevos $version)"
            label.tooltip = javafx.scene.control.Tooltip(
                "The RetroAchievements native façade was loaded successfully."
            )
        } else {
            label.text = "Status: native library unavailable"
            label.tooltip = javafx.scene.control.Tooltip(
                "The native rcheevos_facade shared library was not found on the\n" +
                "classpath. Achievement tracking is disabled for this session.\n\n" +
                "How to enable:\n" +
                "  1. Run './gradlew buildNative' to compile the façade.\n" +
                "  2. The library is auto-copied into the runnable JAR.\n\n" +
                "Headless tools (replay, bootcheck) deliberately skip the library."
            )
        }
    }

    private fun initializeRaSignInManager() {
        val service = raService
        val manager = try {
            com.github.alondero.nestlin.session.RaSignInManager.from(service)
        } catch (t: Throwable) {
            System.err.println("[APP] RA sign-in manager init failed: ${t.javaClass.simpleName}")
            return
        }
        raSignInManagerRef = manager
        raSignInListenerToken = manager.addListener { state ->
            javafx.application.Platform.runLater {
                updateRaMenuForState(state)
                achievementsControllerLazy.bumpGeneration()
                achievementsControllerLazy.refresh()
                updateRaAchievementsMenuForViewModel()
            }
        }
        manager.start()
        updateRaMenuForState(manager.state)
    }

    private var previousSignInState: com.github.alondero.nestlin.session.RaSignInState? = null

    private fun updateRaMenuForState(state: com.github.alondero.nestlin.session.RaSignInState) {
        val signIn = raSignInItem ?: return
        val profile = raProfileItem ?: return
        val signOut = raSignOutItem ?: return
        val prev = previousSignInState
        previousSignInState = state
        val wasSignedIn = prev is com.github.alondero.nestlin.session.RaSignInState.SignedIn
        when (state) {
            is com.github.alondero.nestlin.session.RaSignInState.Unavailable -> {
                signIn.text = "Sign In (unavailable)"
                signIn.isDisable = true
                profile.isDisable = true
                signOut.isDisable = true
            }
            is com.github.alondero.nestlin.session.RaSignInState.SignedOut,
            is com.github.alondero.nestlin.session.RaSignInState.Rejected -> {
                signIn.text = "Sign In..."
                signIn.isDisable = false
                profile.isDisable = true
                signOut.isDisable = true
            }
            is com.github.alondero.nestlin.session.RaSignInState.Authenticating -> {
                signIn.text = "Signing In..."
                signIn.isDisable = true
                profile.isDisable = true
                signOut.isDisable = true
            }
            is com.github.alondero.nestlin.session.RaSignInState.SignedIn -> {
                signIn.text = "Signed In as ${state.account.displayName.ifEmpty { state.account.username }}"
                signIn.isDisable = true
                profile.isDisable = false
                signOut.isDisable = false
                val romLoaded = nestlin.loadedRom != null
                if (romLoaded && !wasSignedIn) {
                    RaAchievementRestartDialog.show(raSignInManagerRef, sessionCoordinator)
                }
            }
            is com.github.alondero.nestlin.session.RaSignInState.Offline -> {
                signIn.text = "Sign In (offline — retry)"
                signIn.isDisable = false
                profile.isDisable = true
                signOut.isDisable = true
            }
        }
    }

    private fun handleRaSignIn() {
        val manager = raSignInManagerRef ?: return
        if (manager.state is com.github.alondero.nestlin.session.RaSignInState.Authenticating) return
        RaLoginDialog(manager).showAndWait()
    }

    private fun handleRaViewProfile() {
        val manager = raSignInManagerRef ?: return
        val existing = raProfileWindow
        if (existing != null) {
            existing.show()
            return
        }
        val window = RaProfileWindow(manager)
        window.stage.showingProperty().addListener { _, _, showing ->
            if (!showing) {
                window.dispose()
                raProfileWindow = null
            }
        }
        raProfileWindow = window
        window.show()
    }

    private fun handleRaSignOut() {
        val manager = raSignInManagerRef ?: return
        manager.signOut()
    }

    private fun handleRaViewAchievements() {
        val existing = raAchievementsWindow
        if (existing != null) {
            existing.show()
            return
        }
        val window = RaAchievementsWindow(
            controller = achievementsControllerLazy,
            signInState = { raSignInManagerRef?.state ?: com.github.alondero.nestlin.session.RaSignInState.SignedOut },
        )
        window.stage.showingProperty().addListener { _, _, showing ->
            achievementsWindowShowing = showing
            if (!showing) {
                window.dispose()
                if (raAchievementsWindow === window) raAchievementsWindow = null
            }
        }
        raAchievementsWindow = window
        achievementsWindowShowing = true
        window.show()
    }

    private fun updateRaAchievementsMenuForViewModel() {
        val item = raAchievementsItem ?: return
        val viewModel = achievementsControllerLazy.currentViewModel
        val enabled = viewModel is com.github.alondero.nestlin.session.RaAchievementsWindowViewModel.Recognized
        item.isDisable = !enabled
    }

    private fun setScaleMode(mode: ScaleMode) {
        if (displayConfig.scale != mode) {
            displayConfig = displayConfig.copy(scale = mode)
            DisplayConfig.save(displayConfig)
        }
        scaleMenuItems[mode]?.isSelected = true
        applyScale(mode)
        println("[APP] Display scale set to ${mode.label()}")
    }

    private fun setFullscreen(enable: Boolean) {
        stage.isFullScreen = enable
    }

    private fun applyScale(mode: ScaleMode) {
        val factor = mode.factor()
        canvas.widthProperty().unbind()
        canvas.heightProperty().unbind()
        if (factor != null) {
            canvas.width = (RESOLUTION_WIDTH * factor).toDouble()
            canvas.height = (RESOLUTION_HEIGHT * factor).toDouble()
            if (!stage.isFullScreen) {
                stage.sizeToScene()
            }
        } else {
            if (!stage.isFullScreen) {
                canvas.width = (RESOLUTION_WIDTH * 3).toDouble()
                canvas.height = (RESOLUTION_HEIGHT * 3).toDouble()
                stage.sizeToScene()
            }
            val widthFactor = javafx.beans.binding.Bindings.createDoubleBinding(
                { (canvasHolder.width / RESOLUTION_WIDTH).coerceAtLeast(1.0) },
                canvasHolder.widthProperty()
            )
            val heightFactor = javafx.beans.binding.Bindings.createDoubleBinding(
                { (canvasHolder.height / RESOLUTION_HEIGHT).coerceAtLeast(1.0) },
                canvasHolder.heightProperty()
            )
            val fitFactor = javafx.beans.binding.Bindings.min(widthFactor, heightFactor)
            canvas.widthProperty().bind(fitFactor.multiply(RESOLUTION_WIDTH.toDouble()))
            canvas.heightProperty().bind(fitFactor.multiply(RESOLUTION_HEIGHT.toDouble()))
        }
    }

    private fun updateTitle() {
        val gameName = nestlin.currentGameName()
        val base = if (gameName.isNotEmpty()) "Nestlin - $gameName" else "Nestlin"
        stage.title = if (nestlin.config.paused) "$base (Paused)" else base
    }

    private fun updateRecentMenu(recentRoms: List<Path>) {
        recentRomsMenu.items.clear()
        if (recentRoms.isEmpty()) {
            val emptyItem = MenuItem("(empty)")
            emptyItem.isDisable = true
            recentRomsMenu.items.add(emptyItem)
        } else {
            for (path in recentRoms) {
                val item = MenuItem(path.fileName.toString())
                item.setOnAction { loadRom(path) }
                recentRomsMenu.items.add(item)
            }
        }
    }

    private fun loadRom(path: Path) {
        stopEmulation()
        sessionCoordinator.loadRom(path)
        clearPauseState()
        startEmulation()
    }

    private fun handleSaveState() {
        if (nestlin.loadedRom == null) {
            showError("No ROM Loaded", "Load a game before saving state.")
            return
        }
        val chooser = FileChooser()
        chooser.title = "Save Nestlin State"
        chooser.extensionFilters.add(FileChooser.ExtensionFilter("Nestlin Save (*.nstl)", "*.nstl"))
        chooser.initialFileName = defaultSaveFileName()
        val file = chooser.showSaveDialog(stage) ?: return
        performWithEmulationPaused {
            try {
                nestlin.saveState(file.toPath())
                println("[STATE] Saved to: ${file.absolutePath}")
                showToast("Saved ${file.name}")
            } catch (e: Exception) {
                println("[STATE] Save failed: ${e.message}")
                e.printStackTrace()
                showToast("Save failed: ${e.message ?: "unknown error"}", ToastSeverity.ERROR)
                Platform.runLater { showError("Save Failed", e.message ?: "Unknown error") }
            }
        }
    }

    private fun handleLoadState() {
        if (nestlin.loadedRom == null) {
            showError("No ROM Loaded", "Load a game before loading state.")
            return
        }
        val chooser = FileChooser()
        chooser.title = "Load Nestlin State"
        chooser.extensionFilters.add(FileChooser.ExtensionFilter("Nestlin Save (*.nstl)", "*.nstl"))
        val file = chooser.showOpenDialog(stage) ?: return
        performWithEmulationPaused {
            try {
                nestlin.loadState(file.toPath())
                println("[STATE] Loaded from: ${file.absolutePath}")
                showToast("Loaded ${file.name}")
            } catch (e: SaveState.IncompatibleSaveStateException) {
                println("[STATE] Incompatible save: ${e.message}")
                showToast("Incompatible: ${e.message ?: "unknown reason"}", ToastSeverity.ERROR)
            } catch (e: Exception) {
                println("[STATE] Load failed: ${e.message}")
                e.printStackTrace()
                showToast("Load failed: ${e.message ?: "unknown error"}", ToastSeverity.ERROR)
                Platform.runLater { showError("Load Failed", e.message ?: "Unknown error") }
            }
        }
    }

    private fun handleSlotSave(slot: Int) {
        if (nestlin.loadedRom == null) return
        val frameRgb = frameBuffers.snapshotLatest()
        performWithEmulationPaused {
            try {
                val stateOut = java.io.ByteArrayOutputStream()
                nestlin.saveState(stateOut)
                saveStateSlotManager.save(slot, stateOut.toByteArray(), frameRgb)
                println("[STATE] Saved slot $slot: ${saveStateSlotManager.statePath(slot)}")
                showToast("Saved to slot $slot")
                Platform.runLater { updateSlotMenu() }
            } catch (e: Exception) {
                println("[STATE] Slot $slot save failed: ${e.message}")
                e.printStackTrace()
                showToast("Slot $slot save failed: ${e.message ?: "unknown error"}", ToastSeverity.ERROR)
            }
        }
    }

    private fun handleSlotLoad(slot: Int) {
        if (nestlin.loadedRom == null) return
        performWithEmulationPaused {
            try {
                val stateBytes = saveStateSlotManager.loadStateBytes(slot)
                nestlin.loadState(java.io.ByteArrayInputStream(stateBytes))
                println("[STATE] Loaded slot $slot: ${saveStateSlotManager.statePath(slot)}")
                showToast("Loaded slot $slot")
            } catch (e: java.nio.file.NoSuchFileException) {
                println("[STATE] Slot $slot is empty")
                showToast("Slot $slot is empty", ToastSeverity.SUBTLE)
            } catch (e: SaveState.IncompatibleSaveStateException) {
                println("[STATE] Slot $slot is incompatible: ${e.message}")
                showToast("Slot $slot incompatible: ${e.message ?: "unknown reason"}", ToastSeverity.ERROR)
            } catch (e: Exception) {
                println("[STATE] Slot $slot load failed: ${e.message}")
                e.printStackTrace()
                showToast("Slot $slot load failed: ${e.message ?: "unknown error"}", ToastSeverity.ERROR)
            }
        }
    }

    private fun updateSlotMenu() {
        if (nestlin.loadedRom == null) {
            for (n in 1..9) {
                slotMenuItems[n]?.let {
                    it.text = "Slot $n (no ROM loaded)"
                    it.isDisable = true
                }
            }
            return
        }
        for (n in 1..9) {
            val item = slotMenuItems[n] ?: continue
            val lm = try { saveStateSlotManager.lastModifiedMillis(n) } catch (e: Exception) { null }
            if (lm == null) {
                item.text = "Slot $n (empty)"
                item.isDisable = true
            } else {
                val stamp = java.time.Instant.ofEpochMilli(lm)
                    .atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                item.text = "Slot $n  -  $stamp"
                item.isDisable = false
            }
        }
    }

    private fun isSlotKey(code: javafx.scene.input.KeyCode): Boolean =
        code in SLOT_KEYS

    private fun slotNumberFromKey(code: javafx.scene.input.KeyCode): Int =
        SLOT_KEYS.indexOf(code) + 1

    private fun defaultSaveFileName(): String {
        val romName = nestlin.loadedRom?.sourcePath?.fileName?.toString()
            ?.removeSuffix(".nes")?.removeSuffix(".7z") ?: "state"
        return "$romName.nstl"
    }

    private fun performWithEmulationPaused(action: () -> Unit) {
        stopEmulation()
        try {
            action()
        } finally {
            startEmulation()
        }
    }

    private fun showError(title: String, message: String) {
        val alert = javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR)
        alert.title = title
        alert.headerText = null
        alert.contentText = message
        alert.showAndWait()
    }


    private fun handleStartRecording(anchorCurrentState: Boolean = true) {
        if (nestlin.loadedRom == null) {
            showError("No ROM Loaded", "Load a game before recording.")
            return
        }
        if (movieState != MovieState.NONE) return

        val chooser = FileChooser()
        chooser.title = "Record Movie"
        chooser.extensionFilters.add(
            FileChooser.ExtensionFilter("FCEUX Movie (*.fm2)", "*.fm2")
        )
        chooser.initialFileName = defaultMovieFileName()
        val file = chooser.showSaveDialog(stage) ?: return

        val rom = nestlin.loadedRom!!.sourcePath ?: run {
            showError("No ROM File",
                "Recording requires a ROM loaded from a file (the current ROM was " +
                    "loaded from in-memory bytes and has no path).")
            return
        }
        val romImage = rom.load() ?: run {
            showError("Recording Failed", "Could not load ROM: $rom")
            return
        }
        val checksum = Fm2Format.romChecksum(romImage)
        val palFlag = nestlin.currentRegion() == Region.PAL

        var recorder: MovieLiveRecorder? = null
        performWithEmulationPaused {
            if (!anchorCurrentState) {
                resetRomForMovieSession(rom)
            }

            nestlin.getController1().pendingButtons = nestlin.getController1().buttons
            nestlin.getController2().pendingButtons = nestlin.getController2().buttons

            val created = MovieLiveRecorder(
                nestlin = nestlin,
                romFilename = rom.fileName.toString(),
                romChecksum = checksum,
                palFlag = palFlag,
            )
            if (anchorCurrentState) {
                created.captureAnchor()
            }
            created.start()
            recorder = created
        }
        liveRecorder = recorder
        activeMoviePath = file.toPath()
        movieState = MovieState.RECORDING
        updateEmulationMenu()
        val startDescription = if (anchorCurrentState) "from current state" else "from power-on"
        println("[MOVIE] Recording started ($startDescription) → ${file.absolutePath}")
    }

    private fun handleStopMovie() {
        when (movieState) {
            MovieState.NONE -> return
            MovieState.RECORDING -> {
                val recorder = liveRecorder ?: return
                val movie = recorder.stopAndSnapshot()
                liveRecorder = null
                movieState = MovieState.NONE

                val target = activeMoviePath
                if (target == null) {
                    println("[MOVIE] Recording stopped (${movie.length} frames); no file to save to")
                } else {
                    try {
                        java.nio.file.Files.newOutputStream(target).use { out ->
                            out.write(Fm2Format.write(movie).toByteArray(Charsets.UTF_8))
                        }
                        println("[MOVIE] Recording saved (${movie.length} frames) → $target")
                    } catch (e: Exception) {
                        showError("Save Failed", "Could not write FM2: ${e.message}")
                    }
                }
                activeMoviePath = null
            }
            MovieState.PLAYING -> {
                val player = livePlayer ?: return
                val played = player.framesDrivenCount
                player.stop()
                livePlayer = null
                movieState = MovieState.NONE
                activeMoviePath = null
                println("[MOVIE] Playback stopped after $played / ${player.totalFrames} frames")
            }
        }
        nestlin.getController1().pendingButtons = nestlin.getController1().buttons
        nestlin.getController2().pendingButtons = nestlin.getController2().buttons
        updateEmulationMenu()
    }

    private fun handlePlayMovie() {
        if (nestlin.loadedRom == null) {
            showError("No ROM Loaded", "Load a game before playing a movie.")
            return
        }
        if (movieState != MovieState.NONE) return

        val chooser = FileChooser()
        chooser.title = "Play Movie"
        chooser.extensionFilters.add(
            FileChooser.ExtensionFilter("FCEUX Movie (*.fm2)", "*.fm2")
        )
        val file = chooser.showOpenDialog(stage) ?: return

        val movie = try {
            java.nio.file.Files.newInputStream(file.toPath()).use { input ->
                Fm2Format.read(input.readBytes().toString(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            showError("Load Failed", "Could not parse FM2: ${e.message}")
            return
        }
        if (movie.inputs.isEmpty()) {
            showError("Empty Movie", "The selected .fm2 file has no input rows.")
            return
        }
        try {
            validateMoviePlayback(movie, nestlin)
        } catch (e: IllegalArgumentException) {
            showError("Unsupported Movie", e.message ?: "The selected movie uses unsupported input devices.")
            return
        } catch (e: SaveState.IncompatibleSaveStateException) {
            showError("Unsupported Movie", e.message ?: "The selected movie uses an incompatible savestate.")
            return
        }

        val rom = nestlin.loadedRom!!.sourcePath ?: run {
            showError("No ROM File",
                "Playing a movie requires the ROM to be loaded from a file " +
                    "(the current ROM has no on-disk path).")
            return
        }
        var player: MovieLivePlayer? = null
        var playbackError: Exception? = null
        performWithEmulationPaused {
            resetRomForMovieSession(rom)
            val created = MovieLivePlayer(
                nestlin = nestlin,
                movie = movie,
                serviceReset = { sessionCoordinator.resetServiceRuntime() },
            )
            try {
                created.start()
                player = created
            } catch (e: Exception) {
                playbackError = e
            }
        }
        val error = playbackError
        if (error != null) {
            showError("Unsupported Movie", error.message ?: "The selected movie could not be started.")
            return
        }
        livePlayer = player
        activeMoviePath = file.toPath()
        movieState = MovieState.PLAYING
        updateEmulationMenu()
        val startDescription = if (movie.savestateBase64.isNullOrEmpty()) "from power-on" else "from savestate"
        println("[MOVIE] Playing ${movie.inputs.size}-frame movie $startDescription → ${file.absolutePath}")
    }

    private fun cancelMovieSession() {
        if (movieState == MovieState.NONE) return
        liveRecorder?.cancel()
        liveRecorder = null
        livePlayer?.stop()
        livePlayer = null
        movieState = MovieState.NONE
        activeMoviePath = null
        updateEmulationMenu()
    }

    private fun refreshMovieIndicator() {
        if (movieState == MovieState.PLAYING && livePlayer?.isFinished == true) {
            handleStopMovie()
        }

        val text = when (movieState) {
            MovieState.NONE -> ""
            MovieState.RECORDING -> {
                val n = liveRecorder?.frameCount ?: 0
                "● REC $n"
            }
            MovieState.PLAYING -> {
                val n = (livePlayer?.currentRow ?: -1) + 1
                val total = livePlayer?.totalFrames ?: 0
                if (livePlayer?.isFinished == true) "▶ END" else "▶ PLAY $n/$total"
            }
        }
        if (text != movieIndicatorText) {
            movieIndicatorText = text
            movieIndicator.text = text
        }
        val shouldShow = movieState != MovieState.NONE
        if (movieIndicator.isVisible != shouldShow) {
            movieIndicator.isVisible = shouldShow
        }
        val color = when (movieState) {
            MovieState.RECORDING -> javafx.scene.paint.Color.web("#FF4040")
            MovieState.PLAYING -> javafx.scene.paint.Color.web("#40FF40")
            else -> javafx.scene.paint.Color.web("#FF4040")
        }
        if (movieIndicator.fill != color) {
            movieIndicator.fill = color
        }
    }

    private fun defaultMovieFileName(): String {
        val romName = nestlin.loadedRom?.sourcePath?.fileName?.toString()
            ?.removeSuffix(".nes")?.removeSuffix(".7z") ?: "movie"
        return "$romName.fm2"
    }

    private fun resetRomForMovieSession(romPath: Path) {
        sessionCoordinator.loadRom(romPath)
        nestlin.getController1().setButtonBitmap(0)
        nestlin.getController1().pendingButtons = 0
        nestlin.getController2().setButtonBitmap(0)
        nestlin.getController2().pendingButtons = 0
    }

    private fun showToast(text: String, severity: ToastSeverity = ToastSeverity.INFO) {
        toastController.show(text, severity, System.currentTimeMillis())
    }

    private fun refreshToastIndicator(nowMillis: Long) {
        val toast = toastController.currentToast(nowMillis)
        if (toast == null) {
            if (toastIndicator.isVisible) toastIndicator.isVisible = false
            return
        }
        if (toastIndicator.text != toast.text) toastIndicator.text = toast.text
        val targetFill = TOAST_FILLS.getValue(toast.severity)
        if (toastIndicator.textFill != targetFill) toastIndicator.textFill = targetFill
        if (!toastIndicator.isVisible) toastIndicator.isVisible = true
    }

    private fun refreshUnlockOverlay(nowMillis: Long) {
        val notif = sessionCoordinator.notificationController.visibleAt(nowMillis)
        when (notif) {
            null -> {
                if (unlockOverlay.isVisible) unlockOverlay.isVisible = false
                if (systemBanner.isVisible) systemBanner.isVisible = false
            }
            is SystemNotification -> {
                if (unlockOverlay.isVisible) unlockOverlay.isVisible = false
                val text = notif.message
                if (systemBanner.text != text) systemBanner.text = text
                if (!systemBanner.isVisible) systemBanner.isVisible = true
            }
            is UnlockNotification -> {
                if (systemBanner.isVisible) systemBanner.isVisible = false
                val titleLine = "${notif.title}  (${notif.points} pts)"
                val descLine = if (notif.description.isNotEmpty()) notif.description else null
                val combined = if (descLine != null) "$titleLine\n$descLine" else titleLine
                if (unlockOverlay.text != combined) unlockOverlay.text = combined
                if (!unlockOverlay.isVisible) unlockOverlay.isVisible = true
            }
        }
    }

    private fun handleHardReset() {
        if (nestlin.loadedRom == null) {
            val alert = javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR)
            alert.title = "No ROM Loaded"
            alert.contentText = "Please load a game first."
            alert.showAndWait()
            return
        }
        cancelMovieSession()
        stopEmulation()
        sessionCoordinator.powerReset()
        clearPauseState()
        startEmulation()
    }

    private fun handleExit() {
        if (movieState == MovieState.RECORDING) {
            handleStopMovie()
        } else {
            cancelMovieSession()
        }
        stopEmulation()
        sessionCoordinator.shutdown()
        Platform.exit()
    }

    override fun stop() {
        cancelMovieSession()

        nestlin.stop()
        running = false

        screenshotTimer?.cancel()
        screenshotTimer = null

        batteryFlushTimer?.cancel()
        batteryFlushTimer = null
        sessionCoordinator.shutdown()

        gamepadInput.shutdown()

        raSignInListenerToken?.let { token ->
            raSignInManagerRef?.removeListener(token)
        }
        raSignInListenerToken = null
        raSignInManagerRef?.shutdown()
        raProfileWindow?.dispose()
        raProfileWindow = null

        achievementsWindowShowing = false

        audioLine?.stop()
        audioLine?.close()
        audioThread?.join(1000)
    }

    private fun initAudio() {
        if (!audioEnabled) return

        try {
            val formats = listOf(
                AudioFormat(44100f, 16, 1, true, true),
                AudioFormat(44100f, 16, 1, true, false),
                AudioFormat(48000f, 16, 1, true, true),
                AudioFormat(48000f, 16, 1, true, false),
                AudioFormat(44100f, 8, 1, true, true),
                AudioFormat(44100f, 8, 1, true, false)
            )

            var selectedFormat: AudioFormat? = null
            var bestMatch: SourceDataLine? = null

            for (format in formats) {
                try {
                    val info = DataLine.Info(SourceDataLine::class.java, format)
                    val line = AudioSystem.getLine(info) as? SourceDataLine
                    if (line != null) {
                        line.open(format, 8192)
                        line.start()
                        selectedFormat = format
                        bestMatch = line
                        println("[AUDIO] Found compatible format: ${format.sampleRate} Hz, ${format.sampleSizeInBits}-bit, ${if (format.isBigEndian) "big" else "little"}-endian")
                        break
                    }
                } catch (e: Exception) {
                    continue
                }
            }

            if (bestMatch != null && selectedFormat != null) {
                audioLine = bestMatch
                audioThread = thread(isDaemon = true) {
                    audioPlaybackLoop(selectedFormat)
                }
                println("[AUDIO] Audio initialized successfully")
            } else {
                println("[AUDIO] No compatible audio formats found")
                audioEnabled = false
            }
        } catch (e: Exception) {
            println("[AUDIO] Failed to initialize audio: ${e.message}")
            e.printStackTrace()
            audioEnabled = false
        }
    }

    private fun audioPlaybackLoop(format: AudioFormat) {
        val buffer = ByteArray(2048)
        val bytesPerSample = if (format.sampleSizeInBits == 16) 2 else 1
        val maxSamplesPerWrite = buffer.size / bytesPerSample
        val resampler = AudioResampler(nestlin.getAudioSampleRateHz(), format.sampleRate.toDouble())
        val outputSamples = ShortArray(maxSamplesPerWrite)
        val inputSamples = ShortArray(nestlin.getAudioBufferCapacity())
        var exitReason = "stopped"

        var totalIdlePolls = 0
        var totalSilentReads = 0

        while (running && audioEnabled) {
            try {
                val inputCount = nestlin.getAudioSamples(inputSamples)
                if (inputCount > 0) {
                    resampler.push(inputSamples, inputCount)
                } else {
                    totalSilentReads++
                }

                var produced = resampler.resample(outputSamples, maxSamplesPerWrite)
                var wrote = false
                while (produced > 0) {
                    wrote = true
                    val bytes = PcmEncoder.encode(outputSamples, produced, buffer, format.sampleSizeInBits, format.isBigEndian)
                    audioLine?.write(buffer, 0, bytes)
                    produced = resampler.resample(outputSamples, maxSamplesPerWrite)
                }

                if (!wrote) {
                    totalIdlePolls++
                    Thread.sleep(1)
                }
            } catch (e: Exception) {
                if (running && audioEnabled) {
                    println("[AUDIO] Error in audio playback: ${e.message}")
                }
                exitReason = "error"
                break
            }
        }

        println("[AUDIO] Audio thread terminated (${exitReason})")
        println("[AUDIO] Debug: silent reads=${totalSilentReads}, idle polls=${totalIdlePolls}")
    }

    override fun frameUpdated(frame: Frame) {
        val aim = zapperAim
        zapperLightSnapshotState = packZapperLightSnapshot(aim, zapperLightDetected(frame, aim))
        frameBuffers.writeFrame(frame)
    }

    private fun handleInput(code: javafx.scene.input.KeyCode, pressed: Boolean) {
        if (code == javafx.scene.input.KeyCode.S && pressed) {
            captureScreenshot()
            return
        }

        val player = com.github.alondero.nestlin.input.InputConfig.firstPlayerForKey(
            code, inputConfig.keyboard
        ) ?: return
        val controller = when (player) {
            com.github.alondero.nestlin.input.Player.ONE -> nestlin.getController1()
            com.github.alondero.nestlin.input.Player.TWO -> nestlin.getController2()
        }
        val button = inputConfig.getButtonForKey(code, player) ?: return

        when (movieState) {
            MovieState.NONE ->
                controller.setButton(button, pressed)
            MovieState.RECORDING -> {
                val current = controller.pendingButtons
                controller.pendingButtons = if (pressed)
                    current or button.mask
                else
                    current and button.mask.inv()
            }
            MovieState.PLAYING -> {
            }
        }
    }

    private fun captureScreenshot() {
        val frameData = frameBuffers.snapshotLatest()

        thread {
            try {
                val path = screenshotManager.saveScreenshot(frameData, RESOLUTION_WIDTH, RESOLUTION_HEIGHT)
                println("[SCREENSHOT] Saved to: $path")
            } catch (e: IOException) {
                println("[SCREENSHOT] File I/O error: ${e.message}")
            } catch (e: IllegalArgumentException) {
                println("[SCREENSHOT] Invalid parameters: ${e.message}")
            } catch (e: Exception) {
                println("[SCREENSHOT] Unexpected error: ${e.message}")
                e.printStackTrace()
            }
        }
    }

    companion object {
        private const val ZAPPER_CROSSHAIR_SIZE = 24.0
        private const val ZAPPER_CROSSHAIR_CENTER = ZAPPER_CROSSHAIR_SIZE / 2.0

        private val SLOT_KEYS = listOf(
            javafx.scene.input.KeyCode.F1, javafx.scene.input.KeyCode.F2,
            javafx.scene.input.KeyCode.F3, javafx.scene.input.KeyCode.F4,
            javafx.scene.input.KeyCode.F5, javafx.scene.input.KeyCode.F6,
            javafx.scene.input.KeyCode.F7, javafx.scene.input.KeyCode.F8,
            javafx.scene.input.KeyCode.F9
        )

        private val TOAST_FILLS: Map<ToastSeverity, javafx.scene.paint.Color> = mapOf(
            ToastSeverity.INFO   to javafx.scene.paint.Color.web("#FFFFFF"),
            ToastSeverity.SUBTLE to javafx.scene.paint.Color.web("#CCCCCC"),
            ToastSeverity.ERROR  to javafx.scene.paint.Color.web("#FF6B6B"),
        )
    }
}
