package com.melih.mycore.shizuku

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.melih.mycore.IShellService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class ShizukuConnectionState(
    val service: IShellService? = null,
    val statusText: String = "Shizuku aranıyor...",
    val hasPermission: Boolean = false,
    val isBinderAlive: Boolean = false,
    val isBinding: Boolean = false,
    val reconnectAttempt: Int = 0
)

class ShizukuConnectionManager(
    private val packageName: String,
    private val scope: CoroutineScope,
    private val requestCode: Int = 1001,
    private val onPermissionDenied: ((String) -> Unit)? = null
) {
    private val bindMutex = Mutex()
    private val cacheLock = Any()

    private val _state = MutableStateFlow(ShizukuConnectionState())
    val state: StateFlow<ShizukuConnectionState> = _state.asStateFlow()

    @Volatile
    private var isResumed: Boolean = false

    @Volatile
    private var isBound: Boolean = false

    private var reconnectJob: Job? = null
    private var cachedDump: String? = null
    private var cachedDumpTimestampMs: Long = 0L

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("mycore_shell_v2")
            .debuggable(false)
            .version(2)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            reconnectJob?.cancel()
            val alive = binder != null && binder.pingBinder() && binder.isBinderAlive
            val iface = if (alive) {
                try {
                    IShellService.Stub.asInterface(binder)
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            isBound = iface != null
            _state.update {
                it.copy(
                    service = iface,
                    isBinderAlive = iface != null,
                    isBinding = false,
                    reconnectAttempt = 0,
                    statusText = if (iface != null) "Shizuku bağlı" else "Binder yanıt vermiyor"
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBound = false
            invalidateDumpCache()
            _state.update {
                it.copy(
                    service = null,
                    isBinderAlive = false,
                    isBinding = false,
                    statusText = if (isResumed) "Bağlantı koptu, yeniden bağlanıyor..." else "Bağlantı kesildi"
                )
            }
            if (isResumed) {
                scheduleReconnect()
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        scope.launch { checkAndBind(forceRebind = false) }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        reconnectJob?.cancel()
        isBound = false
        invalidateDumpCache()
        _state.update {
            it.copy(
                service = null,
                hasPermission = false,
                isBinderAlive = false,
                isBinding = false,
                reconnectAttempt = 0,
                statusText = "Shizuku kapalı"
            )
        }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { code, grantResult ->
            if (code != requestCode) return@OnRequestPermissionResultListener
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                _state.update { it.copy(hasPermission = true, statusText = "İzin verildi, bağlanıyor...") }
                scope.launch { bindServiceInternal(force = false) }
            } else {
                val msg = "Shizuku izni reddedildi"
                _state.update {
                    it.copy(
                        hasPermission = false,
                        isBinding = false,
                        statusText = msg
                    )
                }
                onPermissionDenied?.invoke(msg)
            }
        }

    fun attachListeners() {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (e: Exception) {
            _state.update { it.copy(statusText = "Shizuku dinleyici hatası: ${e.message}") }
        }
        scope.launch { checkAndBind(forceRebind = false) }
    }

    fun detachListeners() {
        reconnectJob?.cancel()
        isResumed = false
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        } catch (_: Exception) {
        }
        unbindServiceSafely()
        invalidateDumpCache()
    }

    fun onActivityResume() {
        isResumed = true
        scope.launch {
            val current = _state.value.service
            if (isServiceAlive(current)) {
                _state.update { it.copy(isBinderAlive = true, statusText = "Shizuku bağlı") }
            } else {
                checkAndBind(forceRebind = true)
            }
        }
    }

    fun onActivityPause() {
        isResumed = false
        reconnectJob?.cancel()
    }

    fun requestPermissionOrBind() {
        scope.launch {
            if (!pingShizukuBinder()) {
                val msg = "Önce Shizuku uygulamasını başlatın"
                _state.update { it.copy(statusText = msg, isBinding = false) }
                onPermissionDenied?.invoke(msg)
                return@launch
            }
            if (hasShizukuPermission()) {
                _state.update { it.copy(hasPermission = true) }
                bindServiceInternal(force = false)
            } else {
                _state.update { it.copy(hasPermission = false, statusText = "İzin bekleniyor") }
                try {
                    Shizuku.requestPermission(requestCode)
                } catch (e: Exception) {
                    _state.update { it.copy(statusText = "İzin isteği hatası: ${e.message}") }
                }
            }
        }
    }

    fun rebindIfDead() {
        scope.launch { checkAndBind(forceRebind = true) }
    }

    suspend fun checkAndBind(forceRebind: Boolean) {
        if (!pingShizukuBinder()) {
            isBound = false
            invalidateDumpCache()
            _state.update {
                it.copy(
                    service = null,
                    isBinderAlive = false,
                    isBinding = false,
                    statusText = "Shizuku kapalı"
                )
            }
            return
        }

        if (!hasShizukuPermission()) {
            _state.update {
                it.copy(
                    hasPermission = false,
                    isBinding = false,
                    statusText = "İzin bekleniyor"
                )
            }
            return
        }

        _state.update { it.copy(hasPermission = true) }
        val existing = _state.value.service
        if (!forceRebind && isServiceAlive(existing)) {
            _state.update { it.copy(isBinderAlive = true, statusText = "Shizuku bağlı") }
            return
        }
        bindServiceInternal(force = forceRebind)
    }

    suspend fun fetchFilteredDump(
        timeoutMs: Long = 2_200L,
        maxCacheAgeMs: Long = 1_500L
    ): String? {
        val now = System.currentTimeMillis()
        val cachedSnapshot = synchronized(cacheLock) {
            val d = cachedDump
            if (d != null && (now - cachedDumpTimestampMs) <= maxCacheAgeMs) d else null
        }
        if (cachedSnapshot != null) return cachedSnapshot

        val svc = _state.value.service
        if (!isServiceAlive(svc)) {
            _state.update { it.copy(service = null, isBinderAlive = false) }
            if (isResumed) scheduleReconnect()
            return synchronized(cacheLock) { cachedDump }
        }

        val result = try {
            withTimeoutOrNull(timeoutMs.coerceAtLeast(300L)) {
                withContext(Dispatchers.IO) {
                    svc?.getFilteredBatteryDump()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }

        if (!result.isNullOrBlank()) {
            synchronized(cacheLock) {
                cachedDump = result
                cachedDumpTimestampMs = System.currentTimeMillis()
            }
            _state.update { it.copy(isBinderAlive = true, statusText = "Shizuku bağlı") }
            return result
        }

        if (!isServiceAlive(_state.value.service)) {
            _state.update { it.copy(service = null, isBinderAlive = false) }
            if (isResumed) scheduleReconnect()
        }
        return synchronized(cacheLock) { cachedDump }
    }

    suspend fun fetchFullDump(timeoutMs: Long = 4_000L): String {
        val svc = _state.value.service
        if (!isServiceAlive(svc)) {
            return "Shizuku bağlı değil veya servis yanıt vermiyor."
        }
        return try {
            withTimeoutOrNull(timeoutMs.coerceAtLeast(500L)) {
                withContext(Dispatchers.IO) {
                    svc?.getFullBatteryDump() ?: "Boş dump döndü."
                }
            } ?: "Dump işlemi zaman aşımına uğradı (${timeoutMs} ms)."
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            "Dump hatası: ${e.message ?: "Bilinmeyen hata"}"
        }
    }

    fun invalidateDumpCache() {
        synchronized(cacheLock) {
            cachedDump = null
            cachedDumpTimestampMs = 0L
        }
    }

    private suspend fun bindServiceInternal(force: Boolean) {
        bindMutex.withLock {
            val current = _state.value
            if (!force && current.isBinding) return
            if (!force && isBound && isServiceAlive(current.service)) return

            if (force && isBound) {
                unbindServiceSafely()
            }

            _state.update { it.copy(isBinding = true, statusText = "Shizuku servisine bağlanılıyor...") }
            try {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
                isBound = true
            } catch (e: Exception) {
                isBound = false
                _state.update {
                    it.copy(
                        service = null,
                        isBinderAlive = false,
                        isBinding = false,
                        statusText = "Bağlantı hatası: ${e.message ?: "Bilinmeyen hata"}"
                    )
                }
                if (isResumed) scheduleReconnect()
            }
        }
    }

    private fun scheduleReconnect() {
        if (!isResumed) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val attempt = (_state.value.reconnectAttempt + 1).coerceAtMost(6)
            val delayMs = (750L * (1 shl (attempt - 1))).coerceAtMost(10_000L)
            _state.update {
                it.copy(
                    reconnectAttempt = attempt,
                    statusText = "Yeniden bağlanıyor ($attempt)..."
                )
            }
            delay(delayMs)
            if (isResumed) {
                checkAndBind(forceRebind = true)
            }
        }
    }

    private fun unbindServiceSafely() {
        try {
            if (isBound && pingShizukuBinder()) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
        } catch (_: Exception) {
        } finally {
            isBound = false
        }
    }

    private fun pingShizukuBinder(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Exception) {
        false
    }

    private fun hasShizukuPermission(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Exception) {
        false
    }

    private fun isServiceAlive(service: IShellService?): Boolean {
        if (service == null) return false
        return try {
            val binder = service.asBinder()
            binder.isBinderAlive && binder.pingBinder()
        } catch (_: Exception) {
            false
        }
    }
}
