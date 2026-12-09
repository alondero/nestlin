package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.session.GameSessionCoordinator
import com.github.alondero.nestlin.session.RaSignInManager
import javafx.application.Platform
import javafx.scene.control.Alert
import javafx.scene.control.ButtonBar
import javafx.scene.control.ButtonType
import javafx.scene.layout.Region

object RaAchievementRestartDialog {

    fun show(@Suppress("UNUSED_PARAMETER") manager: RaSignInManager?, coordinator: GameSessionCoordinator) {
        if (Platform.isFxApplicationThread()) {
            showNow(coordinator)
        } else {
            Platform.runLater { showNow(coordinator) }
        }
    }

    private fun showNow(coordinator: GameSessionCoordinator) {
        val alert = Alert(Alert.AlertType.INFORMATION)
        alert.title = "Restart for achievements"
        alert.headerText = "Achievements require a restart"
        alert.contentText = buildString {
            append("You've signed in to RetroAchievements while ")
            append(coordinator.nestlin.currentGameName())
            append(" is running.\n\n")
            append("Activating achievements now would observe only part of the current ")
            append("play session — some frames were already evaluated without the ")
            append("achievement runtime active. To get accurate achievement tracking, ")
            append("restart the game. Your battery-backed save data will be preserved.\n\n")
            append("Continue without achievements to keep playing now and enable them ")
            append("on your next ROM load.")
        }
        alert.dialogPane.minWidth = 480.0
        alert.dialogPane.minHeight = Region.USE_PREF_SIZE

        val restartType = ButtonType("Restart for achievements", ButtonBar.ButtonData.OK_DONE)
        val continueType = ButtonType("Continue without achievements", ButtonBar.ButtonData.CANCEL_CLOSE)
        alert.buttonTypes.setAll(restartType, continueType)

        val result = alert.showAndWait()
        if (result.isPresent && result.get() === restartType) {
            coordinator.restartForAchievements()
        }
    }
}
