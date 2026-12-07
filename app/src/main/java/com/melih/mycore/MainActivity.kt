package com.melih.mycore

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.melih.mycore.background.BatteryGuardService
import com.melih.mycore.background.WorkSchedulers
import com.melih.mycore.data.BatteryLogEntry
import com.melih.mycore.data.BatteryRepository
import com.melih.mycore.data.BatteryStorage
import com.melih.mycore.shizuku.ShellService
import com.melih.mycore.ui.components.DockTabItem
import com.melih.mycore.ui.components.LocalLiquidDockPhysics
import com.melih.mycore.ui.components.MyCoreLiquidDock
import com.melih.mycore.ui.components.OneUiDiagonalBlurReveal
import com.melih.mycore.ui.components.OneUiLiquidGlassFullBlur
import com.melih.mycore.ui.components.fluidTopEdgeFade
import com.melih.mycore.ui.components.liquidDockBackdropRefraction
import com.melih.mycore.ui.components.rememberLiquidDockPhysicsState
import com.melih.mycore.ui.screens.*
import com.melih.mycore.ui.theme.FluidAmbientMeshBackground
import com.melih.mycore.ui.theme.FluidTiltProvider
import com.melih.mycore.ui.theme.OneUiColors
import com.melih.mycore.ui.theme.OneUiPilBakimiTheme
import com.melih.mycore.ui.theme.rememberFluidMeshTimePhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var shellService by mutableStateOf<IShellService?>(null)
    private var shizukuStatus by mutableStateOf("Shizuku aranıyor...")
    private var hasShizukuPermission by mutableStateOf(false)
    private var isActivityResumed by mutableStateOf(false)
    private var isBindingShizuku = false
    private var powerEventTick by mutableIntStateOf(0)
    private var backupRestoredTick by mutableIntStateOf(0)

    private val shizukuRequestCode = 1001

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* handled */ }

    private val csvExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = BatteryStorage.buildCsvExport(this)
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "CSV dosyası kaydedildi", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "CSV hatası: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val backupExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = BatteryStorage.buildFullBackupJson(this)
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Tam yedek dosyası kaydedildi", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Yedekleme hatası: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val backupImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (text != null && BatteryStorage.restoreFullBackupJson(this, text)) {
                    WorkSchedulers.applyNightResistanceSchedule(this, BatteryStorage.getNightResConfig(this))
                    BatteryGuardService.syncServiceState(this)
                    backupRestoredTick++
                    Toast.makeText(this, "Yedek geri yüklendi, veriler güncelleniyor", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Geçersiz veya bozuk yedek dosyası", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Geri yükleme hatası: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val powerStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> powerEventTick++
                Intent.ACTION_POWER_DISCONNECTED -> {
                    BatteryStorage.recordChargeSessionTick(
                        context = applicationContext,
                        isPlugged = false,
                        isCharging = false,
                        currentMa = 0f,
                        voltageV = 0f,
                        powerW = 0f,
                        isExactUnplugEvent = true
                    )
                    powerEventTick++
                }
            }
        }
    }

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("mycore_shell_v2")
            .debuggable(false)
            .version(2)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            isBindingShizuku = false
            if (binder != null && binder.pingBinder()) {
                shellService = IShellService.Stub.asInterface(binder)
                shizukuStatus = "Shizuku bağlı"
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBindingShizuku = false
            shellService = null
            shizukuStatus = "Yeniden bağlanıyor..."
            if (isActivityResumed) checkShizukuAndBind()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        checkShizukuAndBind()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        isBindingShizuku = false
        shellService = null
        hasShizukuPermission = false
        shizukuStatus = "Shizuku kapalı"
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == shizukuRequestCode && grantResult == PackageManager.PERMISSION_GRANTED) {
                hasShizukuPermission = true
                bindShizukuService()
            } else {
                shizukuStatus = "Shizuku izni reddedildi"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)

        registerReceiver(
            powerStateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
        )

        WorkSchedulers.applyNightResistanceSchedule(this, BatteryStorage.getNightResConfig(this))
        BatteryGuardService.syncServiceState(this)

        setContent {
            OneUiPilBakimiTheme {
                FluidTiltProvider {
                    Surface(modifier = Modifier.fillMaxSize(), color = OneUiColors.SolidBackdrop) {
                        MyCoreAppRoot(
                            shellService = shellService,
                            shizukuStatus = shizukuStatus,
                            hasShizukuPermission = hasShizukuPermission,
                            isActivityResumed = isActivityResumed,
                            powerEventTick = powerEventTick,
                            backupRestoredTick = backupRestoredTick,
                            onRequestShizuku = { requestShizukuPermission() },
                            onRebindShizukuIfDead = {
                                shellService = null
                                isBindingShizuku = false
                                if (isActivityResumed) checkShizukuAndBind()
                            },
                            onRequestNotificationPermission = { requestNotifPermissionIfNeeded() },
                            onExportCsv = {
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                csvExportLauncher.launch("MyCore_Pil_$stamp.csv")
                            },
                            onExportBackup = {
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                backupExportLauncher.launch("MyCore_Yedek_$stamp.json")
                            },
                            onImportBackup = {
                                backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        val alive = try {
            shellService?.asBinder()?.isBinderAlive == true
        } catch (_: Exception) {
            false
        }
        if (!alive) {
            shellService = null
            isBindingShizuku = false
            checkShizukuAndBind()
        }
    }

    override fun onPause() {
        super.onPause()
        isActivityResumed = false
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun checkShizukuAndBind() {
        if (!Shizuku.pingBinder()) {
            shellService = null
            isBindingShizuku = false
            shizukuStatus = "Shizuku kapalı"
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            hasShizukuPermission = true
            bindShizukuService()
        } else {
            hasShizukuPermission = false
            shizukuStatus = "İzin bekleniyor"
        }
    }

    private fun requestShizukuPermission() {
        if (Shizuku.pingBinder()) {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                hasShizukuPermission = true
                bindShizukuService()
            } else {
                Shizuku.requestPermission(shizukuRequestCode)
            }
        } else {
            shizukuStatus = "Önce Shizuku uygulamasını başlatın"
            Toast.makeText(this, "Önce Shizuku uygulamasını başlatın", Toast.LENGTH_SHORT).show()
        }
    }

    private fun bindShizukuService() {
        val alive = try {
            shellService?.asBinder()?.isBinderAlive == true
        } catch (_: Exception) {
            false
        }
        if (alive || isBindingShizuku) return
        isBindingShizuku = true
        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (e: Exception) {
            isBindingShizuku = false
            shizukuStatus = "Servis hatası: ${e.message}"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isActivityResumed = false
        try { unregisterReceiver(powerStateReceiver) } catch (_: Exception) {}
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        if (shellService != null) {
            try {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            } catch (_: Exception) {}
        }
    }
}

@Composable
private fun MyCoreAppRoot(
    shellService: IShellService?,
    shizukuStatus: String,
    hasShizukuPermission: Boolean,
    isActivityResumed: Boolean,
    powerEventTick: Int,
    backupRestoredTick: Int,
    onRequestShizuku: () -> Unit,
    onRebindShizukuIfDead: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onExportCsv: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refreshMutex = remember { Mutex() }

    val screenEnterEasing = remember { CubicBezierEasing(0.22f, 0.10f, 0.20f, 1.0f) }
    val screenExitEasing = remember { CubicBezierEasing(0.22f, 0.10f, 0.20f, 1.0f) }

    val rootTabs = remember {
        listOf(MyCoreScreen.HUB, MyCoreScreen.BATTERY_HUB, MyCoreScreen.SETTINGS)
    }
    val dockItems = remember {
        listOf(
            DockTabItem("Merkez", Icons.Rounded.GridView),
            DockTabItem("Pil", Icons.Rounded.Bolt),
            DockTabItem("Ayarlar", Icons.Rounded.Settings)
        )
    }

    val backStack = remember { mutableStateListOf(MyCoreScreen.HUB) }
    val transitionProgress = remember { Animatable(0f) }
    var isTransitioning by remember { mutableStateOf(false) }
    var isExiting by remember { mutableStateOf(false) }
    var isPredictiveSwiping by remember { mutableStateOf(false) }
    var navJob by remember { mutableStateOf<Job?>(null) }

    var forceMicro by remember { mutableStateOf(BatteryStorage.getForceMicro(context)) }
    var fullWaitInSeconds by remember { mutableStateOf(BatteryStorage.getFullWaitInSeconds(context)) }
    var liveConfig by remember { mutableStateOf(BatteryStorage.getLiveConfig(context)) }
    var isRefreshing by remember { mutableStateOf(false) }
    var fullDumpPreview by remember { mutableStateOf<String?>(null) }

    fun navigateTo(target: MyCoreScreen) {
        if (backStack.lastOrNull() == target || isPredictiveSwiping) return
        navJob?.cancel()
        navJob = scope.launch {
            isTransitioning = true
            isExiting = false
            transitionProgress.snapTo(1f)
            backStack.add(target)
            try {
                transitionProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 440, easing = screenEnterEasing)
                )
            } finally {
                if (!isPredictiveSwiping) isTransitioning = false
            }
        }
    }

    fun selectRootTab(tabIndex: Int) {
        val target = rootTabs[tabIndex.coerceIn(0, rootTabs.lastIndex)]
        if (backStack.size == 1 && backStack.first() == target) return
        navJob?.cancel()
        isTransitioning = false
        isExiting = false
        backStack.clear()
        backStack.add(target)
    }

    fun navigateBack() {
        if (backStack.size <= 1 || isPredictiveSwiping) return
        navJob?.cancel()
        navJob = scope.launch {
            isTransitioning = true
            isExiting = true
            try {
                transitionProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 420, easing = screenExitEasing)
                )
                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                transitionProgress.snapTo(0f)
            } finally {
                if (!isPredictiveSwiping) {
                    isExiting = false
                    isTransitioning = false
                }
            }
        }
    }

    PredictiveBackHandler(enabled = backStack.size > 1) { progressFlow ->
        navJob?.cancel()
        navJob = null
        isPredictiveSwiping = true
        isExiting = true
        isTransitioning = true
        val startP = transitionProgress.value.coerceIn(0f, 1f)
        try {
            progressFlow.collect { backEvent ->
                val mapped = (startP + backEvent.progress.coerceIn(0f, 1f) * (1f - startP)).coerceIn(0f, 1f)
                transitionProgress.snapTo(mapped)
            }
            withContext(NonCancellable) {
                transitionProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 340, easing = screenExitEasing)
                )
                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                transitionProgress.snapTo(0f)
                isExiting = false
                isTransitioning = false
                isPredictiveSwiping = false
            }
        } catch (_: CancellationException) {
            navJob = scope.launch {
                isTransitioning = true
                try {
                    transitionProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f)
                    )
                } finally {
                    isExiting = false
                    isTransitioning = false
                    isPredictiveSwiping = false
                }
            }
        }
    }

    var info by remember {
        mutableStateOf(
            BatteryRepository.collectSnapshot(
                context = context,
                liveDump = null,
                inputs = BatteryStorage.buildRepositoryInputs(context)
            )
        )
    }

    suspend fun performRefresh(fetchShizuku: Boolean, sourceLabel: String) {
        refreshMutex.withLock {
            val svc = shellService
            val dump = if (fetchShizuku && svc != null) {
                val binderAlive = try { svc.asBinder().isBinderAlive } catch (_: Exception) { false }
                if (!binderAlive) {
                    withContext(Dispatchers.Main) { onRebindShizukuIfDead() }
                    null
                } else {
                    withTimeoutOrNull(2_500L) {
                        withContext(Dispatchers.IO) {
                            try {
                                svc.getFilteredBatteryDump()
                            } catch (_: Exception) {
                                withContext(Dispatchers.Main) { onRebindShizukuIfDead() }
                                null
                            }
                        }
                    }
                }
            } else null

            val collected = withContext(Dispatchers.IO) {
                val inputs = BatteryStorage.buildRepositoryInputs(context)
                val result = BatteryRepository.collectSnapshot(
                    context = context,
                    liveDump = dump,
                    inputs = inputs,
                    sourceLabel = sourceLabel,
                    onNewPeak100Detected = { mah, ts -> BatteryStorage.savePeak100Mah(context, mah, ts) }
                )
                if (result.shizukuLiveConnected) {
                    BatteryStorage.saveDeepSnapshot(context, result.deepData)
                }
                val updatedSession = BatteryStorage.recordChargeSessionTick(
                    context = context,
                    isPlugged = result.isPlugged,
                    isCharging = result.isCharging,
                    currentMa = result.currentNowMa,
                    voltageV = result.voltageVolts,
                    powerW = result.powerWatts,
                    adapterMaxMa = result.deepData.maxChargingCurrentMa,
                    adapterMaxV = result.deepData.maxChargingVoltageV,
                    protocolLabel = result.chargeProtocolDisplay
                )
                result.copy(lastChargeSession = updatedSession)
            }
            info = collected
        }
    }

    LaunchedEffect(backupRestoredTick) {
        if (backupRestoredTick > 0) {
            forceMicro = BatteryStorage.getForceMicro(context)
            fullWaitInSeconds = BatteryStorage.getFullWaitInSeconds(context)
            liveConfig = BatteryStorage.getLiveConfig(context)
            performRefresh(fetchShizuku = shellService != null, sourceLabel = "Yedek")
        }
    }

    LaunchedEffect(powerEventTick) {
        if (powerEventTick > 0 && isActivityResumed) {
            delay(500L)
            performRefresh(fetchShizuku = shellService != null, sourceLabel = "Güç")
        }
    }

    LaunchedEffect(shellService, forceMicro, fullWaitInSeconds, liveConfig, isActivityResumed) {
        if (!isActivityResumed) return@LaunchedEffect
        if (!liveConfig.enabled) {
            performRefresh(fetchShizuku = shellService != null, sourceLabel = "Açılış")
            return@LaunchedEffect
        }
        val intervalMs = liveConfig.toMillis().coerceAtLeast(1_500L)
        var lastDeepMs = 0L
        while (true) {
            val now = System.currentTimeMillis()
            val shouldDeep = shellService != null && (intervalMs >= 5_000L || now - lastDeepMs >= 5_000L)
            if (!isRefreshing) {
                performRefresh(fetchShizuku = shouldDeep, sourceLabel = "Canlı")
                if (shouldDeep) lastDeepMs = now
            }
            delay(intervalMs)
        }
    }

    val shizukuConnected = shellService != null && hasShizukuPermission
    val refreshAction: () -> Unit = {
        if (!isRefreshing) {
            scope.launch {
                isRefreshing = true
                try {
                    performRefresh(fetchShizuku = true, sourceLabel = "Manuel")
                    delay(220L)
                } finally {
                    isRefreshing = false
                }
            }
        }
    }

    @Composable
    fun RenderScreen(screen: MyCoreScreen, isRootSlot: Boolean) {
        when (screen) {
            MyCoreScreen.HUB -> HubScreen(
                info = info,
                shizukuStatus = shizukuStatus,
                shizukuConnected = shizukuConnected,
                isRefreshing = isRefreshing,
                onRefreshNow = refreshAction,
                onRequestShizuku = onRequestShizuku,
                onNavigate = { navigateTo(it) }
            )

            MyCoreScreen.BATTERY_HUB -> BatteryHubScreen(
                info = info,
                shizukuConnected = shizukuConnected,
                isRefreshing = isRefreshing,
                showBackButton = !isRootSlot,
                onBack = { navigateBack() },
                onRefreshNow = refreshAction,
                onRequestShizuku = onRequestShizuku,
                onNavigate = { navigateTo(it) }
            )

            MyCoreScreen.BATTERY_DETAIL -> BatteryDetailScreen(
                info = info,
                onBack = { navigateBack() },
                onRefreshNow = refreshAction,
                onOpenChargeLearner = { navigateTo(MyCoreScreen.CHARGE_LEARNER) }
            )

            MyCoreScreen.HEALTH_CAPACITY -> HealthCapacityScreen(
                info = info,
                onBack = { navigateBack() }
            )

            MyCoreScreen.THERMAL_RESISTANCE -> ThermalResistanceScreen(
                info = info,
                onBack = { navigateBack() },
                onDataChanged = refreshAction
            )

            MyCoreScreen.CHARGE_LEARNER -> ChargeLearnerScreen(
                info = info,
                onBack = { navigateBack() }
            )

            MyCoreScreen.BATTERY_AGE -> BatteryAgeScreen(
                info = info,
                onBack = { navigateBack() },
                onDataChanged = refreshAction
            )

            MyCoreScreen.THERMAL_GUARD -> ThermalGuardScreen(
                onBack = { navigateBack() },
                onRequestNotificationPermission = onRequestNotificationPermission
            )

            MyCoreScreen.AUTO_LOG -> AutoLogScreen(
                onBack = { navigateBack() },
                onManualLogNow = { onFinished ->
                    scope.launch {
                        performRefresh(fetchShizuku = true, sourceLabel = "Manuel")
                        val snap = info
                        val entry = BatteryLogEntry(
                            timestampMillis = System.currentTimeMillis(),
                            triggerType = "Manuel",
                            shizukuSuccess = snap.shizukuLiveConnected,
                            levelPercent = snap.levelPercent,
                            tempCelsius = snap.tempCelsius,
                            voltageVolts = snap.voltageVolts,
                            currentNowMa = snap.currentNowMa,
                            healthAsocPercent = snap.deepData.healthAsocPercent,
                            healthBsohPercent = snap.deepData.healthBsohPercent,
                            cycleCount = snap.deepData.cycleCount,
                            recordMaxTempC = snap.deepData.recordMaxTempC,
                            recordMaxCurrentMa = snap.deepData.recordMaxCurrentMa,
                            fullWaitMinutes = snap.deepData.fullWaitRawMinutes,
                            resistanceMohm = snap.nightAverageResistanceMohm
                                ?: snap.measuredResistanceMohm
                                ?: snap.modelResistanceMohm
                        )
                        withContext(Dispatchers.IO) { BatteryStorage.appendEntry(context, entry) }
                        onFinished()
                    }
                }
            )

            MyCoreScreen.SETTINGS -> SettingsScreen(
                shizukuStatus = shizukuStatus,
                shizukuConnected = shizukuConnected,
                liveConfig = liveConfig,
                forceMicro = forceMicro,
                fullWaitInSeconds = fullWaitInSeconds,
                fullDumpPreview = fullDumpPreview,
                showBackButton = !isRootSlot,
                onRequestShizuku = onRequestShizuku,
                onSaveLiveConfig = { cfg ->
                    liveConfig = cfg
                    BatteryStorage.saveLiveConfig(context, cfg)
                },
                onToggleForceMicro = { v ->
                    forceMicro = v
                    BatteryStorage.saveForceMicro(context, v)
                },
                onToggleFullWaitInSeconds = { v ->
                    fullWaitInSeconds = v
                    BatteryStorage.saveFullWaitInSeconds(context, v)
                },
                onExportBackup = onExportBackup,
                onImportBackup = onImportBackup,
                onExportCsv = onExportCsv,
                onShowFullDump = {
                    scope.launch {
                        fullDumpPreview = withContext(Dispatchers.IO) {
                            try {
                                shellService?.getFullBatteryDump() ?: "Shizuku bağlı değil."
                            } catch (e: Exception) {
                                "Hata: ${e.message}"
                            }
                        }
                    }
                },
                onDismissFullDump = { fullDumpPreview = null },
                onBack = { navigateBack() }
            )
        }
    }

    val showUnderLayer = (isTransitioning || isPredictiveSwiping) && backStack.size >= 2
    val meshTimePhase = rememberFluidMeshTimePhase()
    val isChargingBg = info.isCharging || info.isPlugged
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isOnRootScreen = backStack.size == 1 && rootTabs.contains(backStack.first())
    val activeRootTabIndex = rootTabs.indexOf(backStack.first()).coerceAtLeast(0)
    val dockVisible = isOnRootScreen && !isTransitioning

    val dockPhysics = rememberLiquidDockPhysicsState()
    LaunchedEffect(dockVisible) {
        dockPhysics.isVisible = dockVisible
    }

    val slidingCardBackdrop = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF154E63),
                Color(0xFF13485E),
                Color(0xFF153D5C),
                Color(0xFF12324E)
            )
        )
    }

    CompositionLocalProvider(LocalLiquidDockPhysics provides dockPhysics) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Katman: Arka plan + tüm ekranlar (Alt dock bölgesi gerçek zamanlı AGSL ile kırılır)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidDockBackdropRefraction(dockPhysics)
            ) {
                FluidAmbientMeshBackground(
                    isCharging = isChargingBg,
                    tempCelsius = info.tempCelsius,
                    sharedTimePhase = meshTimePhase
                )

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val topIndex = backStack.lastIndex

                    backStack.forEachIndexed { index, screen ->
                        key(index, screen) {
                            val isTop = index == topIndex
                            val isUnder = index == topIndex - 1
                            val isSlidingTop = isTop && showUnderLayer

                            val underBlurProvider: () -> Float = remember(isUnder, showUnderLayer) {
                                {
                                    if (isUnder && showUnderLayer) {
                                        (1f - transitionProgress.value.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                                    } else 0f
                                }
                            }
                            val topExitProvider: () -> Float = remember(isTop, isExiting, isPredictiveSwiping) {
                                {
                                    if (isTop && (isExiting || isPredictiveSwiping)) {
                                        transitionProgress.value.coerceIn(0f, 1f)
                                    } else 0f
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val p = if (showUnderLayer) transitionProgress.value.coerceIn(0f, 1f) else 0f
                                        when {
                                            isTop -> {
                                                alpha = 1f
                                                translationX = widthPx * p
                                                val scale = 1f - (0.04f * p)
                                                scaleX = scale
                                                scaleY = scale
                                                shadowElevation = if (p > 0.001f) 24f else 0f
                                                shape = RoundedCornerShape((28f * p).dp)
                                                clip = p > 0.001f
                                            }
                                            isUnder && showUnderLayer -> {
                                                alpha = 1f
                                                translationX = -widthPx * 0.16f * (1f - p)
                                                val underScale = 0.96f + (0.04f * p)
                                                scaleX = underScale
                                                scaleY = underScale
                                            }
                                            else -> {
                                                alpha = 0f
                                                translationX = -widthPx * 2f
                                            }
                                        }
                                    }
                                    .drawBehind {
                                        if (isSlidingTop) {
                                            drawRect(brush = slidingCardBackdrop)
                                        }
                                    }
                                    .drawWithContent {
                                        drawContent()
                                        if (isSlidingTop) {
                                            val p = transitionProgress.value.coerceIn(0f, 1f)
                                            if (p > 0.001f) {
                                                val crPx = (28f * p).dp.toPx()
                                                drawRoundRect(
                                                    color = Color.White.copy(alpha = 0.24f * p),
                                                    cornerRadius = CornerRadius(crPx, crPx),
                                                    style = Stroke(width = 1.dp.toPx())
                                                )
                                            }
                                        }
                                    }
                            ) {
                                OneUiLiquidGlassFullBlur(
                                    strengthProvider = underBlurProvider,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .fluidTopEdgeFade(fadeHeight = topInset + 8.dp)
                                            .navigationBarsPadding()
                                    ) {
                                        if (index == 0) {
                                            RenderScreen(screen = screen, isRootSlot = true)
                                        } else {
                                            OneUiDiagonalBlurReveal(
                                                durationMillis = 560,
                                                delayMillis = 0,
                                                exitProgressProvider = topExitProvider,
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                RenderScreen(screen = screen, isRootSlot = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Katman: Yüzer Liquid Glass Dock ikon/metin ve dokunma katmanı
            AnimatedVisibility(
                visible = dockVisible,
                enter = fadeIn(tween(220)) + slideInVertically { it / 2 },
                exit = fadeOut(tween(160)) + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                MyCoreLiquidDock(
                    items = dockItems,
                    selectedIndex = activeRootTabIndex,
                    onSelectIndex = { selectRootTab(it) }
                )
            }
        }
    }
}
