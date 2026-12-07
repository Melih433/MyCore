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
    val transitionProgress = remember { Animatable(0f
