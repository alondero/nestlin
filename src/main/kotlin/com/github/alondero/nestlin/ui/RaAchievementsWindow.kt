package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.session.RaAchievement
import com.github.alondero.nestlin.session.RaAchievementsController
import com.github.alondero.nestlin.session.RaAchievementsWindowViewModel
import com.github.alondero.nestlin.session.RaImageCache
import com.github.alondero.nestlin.session.RaSignInState
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Label
import javafx.scene.control.ListView
import javafx.scene.control.ProgressBar
import javafx.scene.control.Separator
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.scene.text.Font
import javafx.scene.text.FontWeight
import javafx.stage.Modality
import javafx.stage.Stage
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class RaAchievementsWindow(
    private val controller: RaAchievementsController,
    private val signInState: () -> RaSignInState,
    private val imageCache: RaImageCache = RaImageCache(),
) {

    private var listenerToken: RaAchievementsController.ListenerToken? = null

    @Volatile private var lastAppliedGeneration: Long = -1L

    val stage: Stage = Stage()

    private val headerBadge: ImageView = ImageView().apply {
        fitWidth = 64.0
        fitHeight = 64.0
        isPreserveRatio = true
        isSmooth = false
    }
    private val headerTitleLabel: Label = Label("").apply {
        font = Font.font("System", FontWeight.BOLD, 18.0)
    }
    private val headerCountsLabel: Label = Label("").apply {
        font = Font.font("System", 12.0)
        textFill = Color.DARKGRAY
    }
    private val headerPointsLabel: Label = Label("").apply {
        font = Font.font("System", 12.0)
        textFill = Color.DARKGRAY
    }
    private val headerProgressBar: ProgressBar = ProgressBar(0.0).apply {
        prefWidth = Double.MAX_VALUE
    }

    private val listView: ListView<Row> = ListView<Row>().apply {
        isFocusTraversable = false
        fixedCellSize = 64.0
    }

    private val placeholderLabel: Label = Label("").apply {
        font = Font.font("System", 14.0)
        textFill = Color.DARKGRAY
        isWrapText = true
        alignment = Pos.TOP_LEFT
        maxWidth = Double.MAX_VALUE
    }
    private val placeholderContainer: VBox = VBox(placeholderLabel).apply {
        padding = Insets(20.0)
        alignment = Pos.TOP_LEFT
        isVisible = false
        isManaged = false
    }

    init {
        stage.title = "RetroAchievements — Loaded Game"
        stage.initModality(Modality.NONE)
        stage.width = 480.0
        stage.height = 640.0

        val root = VBox(10.0).apply {
            padding = Insets(14.0, 18.0, 14.0, 18.0)
            alignment = Pos.TOP_LEFT
        }

        val headerBox = HBox(12.0).apply {
            alignment = Pos.CENTER_LEFT
            children.add(headerBadge)
        }
        val headerText = VBox(4.0).apply {
            children.addAll(headerTitleLabel, headerCountsLabel, headerPointsLabel, headerProgressBar)
            HBox.setHgrow(this, Priority.ALWAYS)
        }
        headerBox.children.add(headerText)

        root.children.addAll(
            headerBox,
            Separator(),
            listView.apply {
                VBox.setVgrow(this, Priority.ALWAYS)
                cellFactory = javafx.util.Callback<ListView<Row>, javafx.scene.control.ListCell<Row>> {
                    AchievementRowCell(imageCache)
                }
                placeholder = placeholderContainer
                selectionModel = null
            },
            placeholderContainer,
        )

        stage.scene = Scene(root)
    }

    sealed interface Row {
        data class Header(val bucketLabel: String, val count: Int) : Row
        data class Achievement(val achievement: RaAchievement) : Row
    }

    private fun flatten(snapshot: com.github.alondero.nestlin.session.RaAchievementListSnapshot): List<Row> {
        val rows = ArrayList<Row>(snapshot.buckets.sumOf { it.achievements.size } + snapshot.buckets.size)
        for (bucket in snapshot.buckets) {
            if (bucket.achievements.isEmpty()) continue
            rows += Row.Header(bucketLabel = bucket.label, count = bucket.achievements.size)
            for (a in bucket.achievements) rows += Row.Achievement(a)
        }
        return rows
    }

    fun show() {
        if (!stage.isShowing) {
            stage.show()
            listenerToken?.let { controller.removeListener(it) }
            listenerToken = controller.addListener { viewModel ->
                if (viewModel.generation != controller.generation) return@addListener
                Platform.runLater { render(viewModel) }
            }
            render(controller.currentViewModel)
        } else {
            stage.requestFocus()
        }
    }

    private fun render(viewModel: RaAchievementsWindowViewModel) {
        if (viewModel.generation != controller.generation) return
        if (viewModel.generation == lastAppliedGeneration) return
        lastAppliedGeneration = viewModel.generation
        when (viewModel) {
            is RaAchievementsWindowViewModel.Unavailable -> renderPlaceholder(
                "RetroAchievements is not available.\n\n${viewModel.reason}",
                showList = false,
                showHeader = false,
            )
            is RaAchievementsWindowViewModel.SignedOut -> renderPlaceholder(
                "Sign in to RetroAchievements to view achievements for the loaded game.\n\n" +
                    "Use RetroAchievements → Sign In… in the menu bar.",
                showList = false,
                showHeader = false,
            )
            is RaAchievementsWindowViewModel.Offline -> renderPlaceholder(
                "RetroAchievements is temporarily offline — achievements will refresh when the connection is restored.\n\n" +
                    "Cause: ${viewModel.cause}",
                showList = false,
                showHeader = false,
            )
            is RaAchievementsWindowViewModel.NoRom -> renderPlaceholder(
                "Load a game to view its achievements.",
                showList = false,
                showHeader = false,
            )
            is RaAchievementsWindowViewModel.Unrecognized -> renderPlaceholder(
                "${viewModel.displayName} is not recognized on RetroAchievements.\n\n" +
                    "This is typical for ROM hacks, translations, or alternate dumps. " +
                    "The game plays normally — achievements simply aren't available.",
                showList = false,
                showHeader = false,
            )
            is RaAchievementsWindowViewModel.NoCoreAchievements -> {
                renderHeader(
                    gameTitle = viewModel.gameTitle,
                    gameImageUrl = viewModel.gameImageUrl,
                    unlocked = 0,
                    total = 0,
                    points = 0,
                    maxPoints = 0,
                )
                renderPlaceholder(
                    "${viewModel.gameTitle} is recognized but has no core achievements.",
                    showList = false,
                    showHeader = true,
                )
            }
            is RaAchievementsWindowViewModel.Recognized -> {
                renderHeaderFromSnapshot(viewModel.snapshot)
                renderListFromSnapshot(viewModel.snapshot)
            }
        }
    }

    private fun renderHeaderFromSnapshot(snapshot: com.github.alondero.nestlin.session.RaAchievementListSnapshot) {
        renderHeader(
            gameTitle = snapshot.gameTitle,
            gameImageUrl = snapshot.gameImageUrl,
            unlocked = snapshot.unlockedCoreAchievements,
            total = snapshot.totalCoreAchievements,
            points = snapshot.unlockedCorePoints,
            maxPoints = snapshot.totalCorePoints,
        )
    }

    private fun renderHeader(
        gameTitle: String,
        gameImageUrl: String,
        unlocked: Int,
        total: Int,
        points: Int,
        maxPoints: Int,
    ) {
        headerTitleLabel.text = gameTitle
        headerCountsLabel.text = "Unlocked $unlocked of $total achievements"
        headerPointsLabel.text = "Earned $points of $maxPoints points"
        val ratio = if (total <= 0) 0.0 else unlocked.toDouble() / total.toDouble()
        headerProgressBar.progress = ratio
        if (gameImageUrl.isNotBlank()) {
            val future = imageCache.fetch(gameImageUrl)
            future.whenComplete { image, _ ->
                Platform.runLater {
                    if (image != null) headerBadge.image = bufferedImageToFxImage(image)
                }
            }
        } else {
            headerBadge.image = null
        }
    }

    private fun renderListFromSnapshot(snapshot: com.github.alondero.nestlin.session.RaAchievementListSnapshot) {
        listView.items = javafx.collections.FXCollections.observableArrayList(flatten(snapshot))
        listView.isVisible = true
        listView.isManaged = true
        placeholderContainer.isVisible = false
        placeholderContainer.isManaged = false
    }

    private fun renderPlaceholder(message: String, showList: Boolean, showHeader: Boolean) {
        placeholderLabel.text = message
        listView.isVisible = showList
        listView.isManaged = showList
        placeholderContainer.isVisible = true
        placeholderContainer.isManaged = true
        if (!showHeader) {
            headerTitleLabel.text = ""
            headerCountsLabel.text = ""
            headerPointsLabel.text = ""
            headerBadge.image = null
            headerProgressBar.progress = 0.0
        }
    }

    fun dispose() {
        listenerToken?.let { controller.removeListener(it) }
        listenerToken = null
        if (stage.isShowing) stage.close()
    }

    private class AchievementRowCell(
        private val imageCache: RaImageCache,
    ) : javafx.scene.control.ListCell<Row>() {

        private val headerLabel: Label = Label().apply {
            font = Font.font("System", FontWeight.BOLD, 13.0)
            textFill = Color.DARKSLATEGRAY
            padding = Insets(8.0, 0.0, 4.0, 0.0)
        }
        private val badge: ImageView = ImageView().apply {
            fitWidth = 32.0
            fitHeight = 32.0
            isPreserveRatio = true
            isSmooth = false
        }
        private val titleLabel: Label = Label().apply {
            font = Font.font("System", FontWeight.BOLD, 12.0)
        }
        private val descriptionLabel: Label = Label().apply {
            font = Font.font("System", 11.0)
            textFill = Color.DARKGRAY
            isWrapText = true
            maxWidth = Double.MAX_VALUE
        }
        private val pointsLabel: Label = Label().apply {
            font = Font.font("System", FontWeight.BOLD, 11.0)
            textFill = Color.DARKSLATEGRAY
        }
        private val progressLabel: Label = Label().apply {
            font = Font.font("System", 11.0)
            textFill = Color.DARKGRAY
        }
        private val lockLabel: Label = Label().apply {
            font = Font.font("System", FontWeight.BOLD, 11.0)
            textFill = Color.GRAY
        }
        private val row: HBox = HBox(8.0).apply {
            alignment = Pos.CENTER_LEFT
            padding = Insets(4.0, 4.0, 4.0, 4.0)
        }
        private val textColumn: VBox = VBox(2.0).apply {
            children.addAll(titleLabel, descriptionLabel)
        }
        private val rightColumn: VBox = VBox(2.0).apply {
            alignment = Pos.TOP_RIGHT
            children.addAll(pointsLabel, progressLabel, lockLabel)
        }

        @Volatile private var lastBadgeUrl: String? = null

        init {
            row.children.add(badge)
            row.children.add(textColumn.apply { HBox.setHgrow(this, Priority.ALWAYS) })
            row.children.add(rightColumn)
        }

        override fun updateItem(item: Row?, empty: Boolean) {
            super.updateItem(item, empty)
            if (empty || item == null) {
                graphic = null
                text = null
                return
            }
            when (item) {
                is Row.Header -> {
                    text = "${item.bucketLabel} (${item.count})"
                    graphic = null
                    badge.image = null
                }
                is Row.Achievement -> {
                    val a = item.achievement
                    titleLabel.text = a.title
                    descriptionLabel.text = a.description
                    pointsLabel.text = "${a.points} pts"
                    text = null
                    graphic = row
                    if (a.isUnlocked) {
                        progressLabel.text = a.measuredProgress
                        lockLabel.text = ""
                    } else {
                        progressLabel.text = a.measuredProgress
                        lockLabel.text = if (a.measuredProgress.isBlank()) "Locked" else "Locked — ${a.measuredProgress}"
                    }
                    val url = if (a.isUnlocked) a.badgeUrlUnlocked else a.badgeUrlLocked.ifBlank { a.badgeUrlUnlocked }
                    if (url.isBlank()) {
                        badge.image = null
                    } else if (url != lastBadgeUrl) {
                        lastBadgeUrl = url
                        badge.image = null
                        imageCache.fetch(url).whenComplete { image, _ ->
                            Platform.runLater {
                                if (lastBadgeUrl == url && image != null) {
                                    badge.image = bufferedImageToFxImage(image)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun bufferedImageToFxImage(buf: BufferedImage): Image {
    val baos = ByteArrayOutputStream()
    ImageIO.write(buf, "PNG", baos)
    return Image(ByteArrayInputStream(baos.toByteArray()))
}

