package com.github.alondero.nestlin.session

data class RaAccount(
    val username: String,
    val displayName: String,
    val score: Int,
    val scoreSoftcore: Int,
    val unreadMessages: Int,
    val avatarUrl: String,
)

sealed class RaSignInState {
    object Unavailable : RaSignInState()
    object SignedOut : RaSignInState()
    object Authenticating : RaSignInState()
    data class SignedIn(val account: RaAccount) : RaSignInState()
    data class Offline(val cause: String) : RaSignInState()
    data class Rejected(val reason: String) : RaSignInState()
}