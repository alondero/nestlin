package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.session.RaAccount
import com.github.alondero.nestlin.session.RaSignInManager
import com.github.alondero.nestlin.session.RaSignInState
import com.github.alondero.nestlin.util.Redactor
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Label
import javafx.scene.control.Separator
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.text.Font
import javafx.scene.text.FontWeight
import javafx.stage.Modality
import javafx.stage.Stage

class RaProfileWindow(
    private val manager: RaSignInManager,
) {
    val stage: Stage = Stage()
    private val displayNameLabel: Label = Label("")
    private val usernameLabel: Label = Label("")
    private val scoreLabel: Label = Label("")
    private val softcoreLabel: Label = Label("")
    private val unreadLabel: Label = Label("")
    private val webProfileLink: Label = Label("")
    private val avatarView: ImageView = ImageView()
    private val placeholderLabel: Label = Label("Sign in to view your RetroAchievements profile.")

    private var token: RaSignInManager.ListenerToken? = null

    init {
        stage.title = "RetroAchievements Profile"
        stage.initModality(Modality.NONE)
        stage.width = 360.0
        stage.height = 320.0

        val root = VBox(10.0).apply {
            padding = Insets(14.0, 18.0, 14.0, 18.0)
            alignment = Pos.TOP_LEFT
        }

        val avatarBox = HBox(10.0).apply {
            alignment = Pos.CENTER_LEFT
            children.add(avatarView.apply {
                fitWidth = 64.0
                fitHeight = 64.0
                isPreserveRatio = true
            })
        }

        val identityBox = VBox(2.0).apply {
            children.addAll(
                displayNameLabel.apply {
                    font = Font.font("System", FontWeight.BOLD, 18.0)
                },
                usernameLabel.apply {
                    font = Font.font("System", FontWeight.NORMAL, 12.0)
                    style = "-fx-text-fill: #808080;"
                },
            )
        }
        avatarBox.children.add(identityBox)
        HBox.setHgrow(identityBox, Priority.ALWAYS)

        val scoresBox = VBox(4.0).apply {
            children.addAll(
                Label("Hardcore points:").apply {
                    style = "-fx-text-fill: #808080;"
                },
                scoreLabel,
                Label("Softcore points:").apply {
                    style = "-fx-text-fill: #808080;"
                },
                softcoreLabel,
                Label("Unread messages:").apply {
                    style = "-fx-text-fill: #808080;"
                },
                unreadLabel,
            )
        }

        val linkBox = VBox(4.0).apply {
            children.addAll(
                Label("Web profile:").apply {
                    style = "-fx-text-fill: #808080;"
                },
                webProfileLink.apply {
                    style = "-fx-text-fill: #2050d0; -fx-underline: true;"
                    text = "https://retroachievements.org/user/${Redactor.redactMessage("")}"
                },
            )
        }

        root.children.addAll(
            avatarBox,
            Separator(),
            scoresBox,
            Separator(),
            linkBox,
            placeholderLabel.apply {
                isVisible = false
                isManaged = false
            },
        )

        stage.scene = Scene(root)
    }

    fun show() {
        if (!stage.isShowing) {
            stage.show()
            token = manager.addListener { state -> render(state) }
            render(manager.state)
        } else {
            stage.requestFocus()
        }
    }

    private fun render(state: RaSignInState) {
        Platform.runLater {
            when (state) {
                is RaSignInState.SignedIn -> renderSignedIn(state.account)
                is RaSignInState.Offline -> renderPlaceholder("Offline — ${Redactor.redactMessage(state.cause)}")
                is RaSignInState.Authenticating -> renderPlaceholder("Signing in…")
                is RaSignInState.SignedOut -> renderPlaceholder("Signed out — sign in to view your profile.")
                is RaSignInState.Rejected -> renderPlaceholder("Signed out — sign in to view your profile.")
                is RaSignInState.Unavailable -> renderPlaceholder("RetroAchievements integration is not available.")
            }
        }
    }

    private fun renderSignedIn(account: RaAccount) {
        placeholderLabel.isVisible = false
        placeholderLabel.isManaged = false
        displayNameLabel.text = account.displayName.ifEmpty { account.username }
        usernameLabel.text = "@${account.username}"
        scoreLabel.text = account.score.toString()
        softcoreLabel.text = account.scoreSoftcore.toString()
        unreadLabel.text = account.unreadMessages.toString()
        webProfileLink.text = "https://retroachievements.org/user/${Redactor.redactMessage(account.username)}"

        if (account.avatarUrl.isNotEmpty()) {
            try {
                avatarView.image = Image(account.avatarUrl, 64.0, 64.0, true, true, true)
            } catch (e: Exception) {
            }
        }
    }

    private fun renderPlaceholder(message: String) {
        displayNameLabel.text = ""
        usernameLabel.text = ""
        scoreLabel.text = ""
        softcoreLabel.text = ""
        unreadLabel.text = ""
        webProfileLink.text = ""
        avatarView.image = null
        placeholderLabel.text = message
        placeholderLabel.isVisible = true
        placeholderLabel.isManaged = true
    }

    fun dispose() {
        token?.let { manager.removeListener(it) }
        token = null
        if (stage.isShowing) stage.close()
    }
}