package com.github.alondero.nestlin.session

import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.CopyOnWriteArrayList

class RaSignInManager internal constructor(
    private val native: NativeRetroAchievementsService?,
    bindings: RaFacadeBindings?,
    handle: Pointer?,
    private val credentialsStore: RaCredentialsStore,
    private val httpBridgeFactory: (RaFacadeBindings, Pointer) -> RaHttpBridge,
) {
    private val bindings: RaFacadeBindings? = bindings
    private val handle: Pointer? = handle

    private val _state: AtomicReference<RaSignInState> = AtomicReference(
        if (bindings != null && handle != null) RaSignInState.SignedOut
        else RaSignInState.Unavailable
    )

    private val listeners: CopyOnWriteArrayList<(RaSignInState) -> Unit> = CopyOnWriteArrayList()

    @Volatile private var bridge: RaHttpBridge? = null

    val state: RaSignInState get() = _state.get()

    internal val isBridgeRunning: Boolean get() = bridge?.isRunning == true

    fun addListener(listener: (RaSignInState) -> Unit): ListenerToken {
        listeners += listener
        return ListenerToken(listener)
    }

    fun removeListener(token: ListenerToken) {
        listeners.remove(token.listener)
    }

    fun start() {
        if (bindings == null || handle == null) return
        val saved = credentialsStore.load() ?: run {
            updateState(RaSignInState.SignedOut)
            return
        }
        attemptTokenLogin(saved)
    }

    fun signInWithPassword(username: String, password: String) {
        if (bindings == null || handle == null) return
        if (_state.get() is RaSignInState.Authenticating) return
        require(username.isNotEmpty()) { "username must not be empty" }
        require(password.isNotEmpty()) { "password must not be empty" }
        beginLogin { bindings.ra_facade_begin_login_with_password(handle, username, password) }
    }

    fun signInWithToken(credentials: RaCredentials) {
        if (bindings == null || handle == null) return
        if (_state.get() is RaSignInState.Authenticating) return
        attemptTokenLogin(credentials)
    }

    fun signOut() {
        if (bindings == null || handle == null) {
            updateState(RaSignInState.SignedOut)
            return
        }
        try {
            bindings.ra_facade_logout(handle)
        } catch (e: UnsatisfiedLinkError) {
        }
        credentialsStore.clear()
        updateState(RaSignInState.SignedOut)
    }

    fun shutdown() {
        bridge?.stop()
        bridge = null
        listeners.clear()
    }

    fun markOffline(cause: String) {
        if (bindings == null || handle == null) return
        updateState(RaSignInState.Offline(cause))
    }

    fun refreshAccount() {
        val account = readAccount() ?: return
        updateState(RaSignInState.SignedIn(account))
    }

    private fun attemptTokenLogin(credentials: RaCredentials) {
        beginLogin { bindings!!.ra_facade_begin_login_with_token(handle!!, credentials.username, credentials.token) }
    }

    private fun beginLogin(begin: () -> Int) {
        ensureBridge().start()
        updateState(RaSignInState.Authenticating)
        val rc = try {
            begin()
        } catch (e: UnsatisfiedLinkError) {
            RaStatus.ERR_DESTROYED
        }
        when (rc) {
            RaStatus.OK -> settleLoginIfDone()
            RaStatus.ERR_LIBRARY_STATE -> settle(
                RaSignInState.Offline("A previous sign-in attempt is still finishing — try again in a moment"),
            )
            else -> settle(RaSignInState.SignedOut)
        }
    }

    private fun settleLoginIfDone() {
        if (bindings == null || handle == null) return
        val rcResult = IntByReference(0)
        val message = ByteArray(LOGIN_MESSAGE_MAX)
        val outcome = try {
            bindings.ra_facade_take_login_result(handle, rcResult, message, message.size)
        } catch (e: UnsatisfiedLinkError) {
            return
        }
        when (outcome) {
            RaLoginOutcome.SUCCEEDED -> {
                val account = readAccount()
                if (account == null) {
                    settle(RaSignInState.Offline("Signed in, but the account details could not be read"))
                } else if (settle(RaSignInState.SignedIn(account))) {
                    persistCredentials()
                }
            }
            RaLoginOutcome.FAILED -> onLoginFailed(rcResult.value, bytesToString(message))
        }
    }

    private fun onLoginFailed(rcResult: Int, reason: String) {
        when (rcResult) {
            RcResult.INVALID_CREDENTIALS, RcResult.EXPIRED_TOKEN, RcResult.ACCESS_DENIED -> {
                if (settle(RaSignInState.Rejected(reason.ifEmpty { "RetroAchievements rejected the sign-in" }))) {
                    credentialsStore.clear()
                }
            }
            RcResult.ABORTED -> settle(RaSignInState.SignedOut)
            else -> settle(RaSignInState.Offline(reason.ifEmpty { "Network error during sign-in" }))
        }
    }

    private fun ensureBridge(): RaHttpBridge {
        bridge?.let { return it }
        if (bindings == null || handle == null) {
            error("Cannot start HTTP bridge without a native handle")
        }
        val created = httpBridgeFactory(bindings, handle)
        created.responseListener = { _, _ -> settleLoginIfDone() }
        bridge = created
        return created
    }

    private fun readAccount(): RaAccount? {
        val info = readUserInfo() ?: return null
        val account = RaAccount(
            username = bytesToString(info.username),
            displayName = bytesToString(info.displayName),
            score = info.score,
            scoreSoftcore = info.scoreSoftcore,
            unreadMessages = info.numUnreadMessages,
            avatarUrl = bytesToString(info.avatarUrl),
        )
        return account.takeIf { it.username.isNotEmpty() }
    }

    private fun readUserInfo(): RaUserInfo? {
        if (bindings == null || handle == null) return null
        val info = RaUserInfo()
        info.write()
        val rc = try {
            bindings.ra_facade_get_user_info(handle, info)
        } catch (e: UnsatisfiedLinkError) {
            return null
        }
        info.read()
        return info.takeIf { rc == RaStatus.OK }
    }

    private fun persistCredentials() {
        val info = readUserInfo() ?: return
        val username = bytesToString(info.username)
        val token = bytesToString(info.token)
        if (username.isNotEmpty() && token.isNotEmpty()) {
            credentialsStore.save(RaCredentials(username = username, token = token))
        }
    }

    private fun settle(next: RaSignInState): Boolean {
        if (!_state.compareAndSet(RaSignInState.Authenticating, next)) return false
        notifyListeners(next)
        return true
    }

    private fun updateState(next: RaSignInState) {
        val previous = _state.getAndSet(next)
        if (previous == next) return
        notifyListeners(next)
    }

    private fun notifyListeners(next: RaSignInState) {
        for (l in listeners) {
            try {
                l(next)
            } catch (e: Exception) {
                System.err.println("[RA] Sign-in listener threw: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun bytesToString(bytes: ByteArray): String {
        val end = bytes.indexOf(0)
        val trimmed = if (end >= 0) bytes.copyOf(end) else bytes
        return String(trimmed, Charsets.UTF_8)
    }

    data class ListenerToken internal constructor(internal val listener: (RaSignInState) -> Unit)

    companion object {
        private const val LOGIN_MESSAGE_MAX = RaEvent.RA_FACADE_ERROR_MAX

        fun from(
            service: RetroAchievementsService,
            credentialsStore: RaCredentialsStore = RaCredentialsStore(),
            transport: RaHttpTransport = JavaHttpClientTransport(),
        ): RaSignInManager {
            val native = service as? NativeRetroAchievementsService
            val manager = RaSignInManager(
                native = native,
                bindings = native?.bridgeBindings(),
                handle = native?.bridgeHandle(),
                credentialsStore = credentialsStore,
                httpBridgeFactory = { b, h ->
                    RaHttpBridge(
                        bindings = b,
                        handle = h,
                        transport = transport,
                    )
                },
            )
            native?.beforeShutdown { manager.shutdown() }
            return manager
        }
    }
}
