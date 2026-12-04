package online.shardul.surroundlink

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.util.Patterns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

private val BgMain = Color(0xFF111317)
private val BgSecondary = Color(0xFF171A20)
private val BgElevated = Color(0xFF20252C)
private val TextPrimary = Color(0xFFF2F5F7)
private val TextSecondary = Color(0xFF9DA8B3)
private val Accent = Color(0xFF7BD8BF)
private val AccentActive = Color(0xFF56BFA2)
private val BorderColor = Color(0xFF30383F)
private val Amber = Color(0xFFE5A94C)
private val Danger = Color(0xFFE06C75)

private data class OfferState(
    val host: String,
    val code: String,
    val fingerprint: String,
    val isBluetooth: Boolean = false
)

class MainActivity : ComponentActivity() {

    private var currentTab by mutableIntStateOf(0)
    private var discoverable by mutableStateOf(true)
    private var btDiscoverable by mutableStateOf(false)
    private var deviceName by mutableStateOf(Build.MODEL ?: "Android Speaker")
    private var autoApproveTrusted by mutableStateOf(true)
    private var keepScreenOn by mutableStateOf(false)
    private var preferBuiltinSpeaker by mutableStateOf(true)
    private var stabilityProfile by mutableStateOf(StabilityProfile.AUTOMATIC)
    private var operatingMode by mutableStateOf(OperatingMode.SYNCHRONIZED_CINEMA)
    private var enginePref by mutableStateOf(Receiver.EnginePreference.AUTO)
    private var pendingOffer by mutableStateOf<OfferState?>(null)
    private var rememberOffer by mutableStateOf(true)
    private var discoveryError by mutableStateOf<String?>(null)
    private var btStatusText by mutableStateOf<String?>(null)
    private var showManualSheet by mutableStateOf(false)
    private var showCalibrationSheet by mutableStateOf(false)
    private var snapshot by mutableStateOf(SpeakerService.snapshot())
    private var trustedList by mutableStateOf<List<TrustedComputer>>(emptyList())

    private var nearby: Nearby? = null
    private var btServer: BluetoothServer? = null
    private var cm: ConnectivityManager? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var pendingWifiJoin: (() -> Unit)? = null

    private val btPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val ok = results.values.all { it }
        if (ok) {
            startBluetoothServer()
        } else {
            btDiscoverable = false
            prefs().edit().putBoolean("bt_discoverable", false).apply()
            discoveryError = "Bluetooth permissions are required to accept direct Bluetooth connections."
        }
    }

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val wifiPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingWifiJoin?.invoke()
        } else {
            discoveryError = "Wi-Fi permission is required to join a private SSID from the app."
        }
        pendingWifiJoin = null
    }

    private fun prefs() = getSharedPreferences("surround_prefs", Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        cm = getSystemService(ConnectivityManager::class.java)
        loadPreferences()
        handleTabIntent(intent)

        SpeakerService.listener = SpeakerService.Listener { s ->
            runOnUiThread {
                snapshot = s
                if (s.active) {
                    pendingOffer = null
                }
                refreshTrusted()
            }
        }
        if (discoverable) startDiscovery()
        if (btDiscoverable) enableBluetoothListener(true)

        setContent {
            val scheme = darkColorScheme(
                primary = Accent,
                onPrimary = BgMain,
                secondary = AccentActive,
                background = BgMain,
                surface = BgSecondary,
                surfaceVariant = BgElevated,
                onBackground = TextPrimary,
                onSurface = TextPrimary,
                onSurfaceVariant = TextSecondary,
                outline = BorderColor,
                error = Danger
            )
            MaterialTheme(colorScheme = scheme) {
                SurroundLinkApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleTabIntent(intent)
    }

    private fun handleTabIntent(intent: Intent?) {
        when (intent?.getStringExtra("tab")) {
            "home" -> currentTab = 0
            "devices" -> currentTab = 1
            "settings" -> currentTab = 2
        }
    }

    private fun loadPreferences() {
        val p = prefs()
        deviceName = p.getString("device_name", Build.MODEL ?: "Android Speaker") ?: "Android Speaker"
        discoverable = p.getBoolean("discoverable_default", true)
        btDiscoverable = p.getBoolean("bt_discoverable", false)
        autoApproveTrusted = p.getBoolean("auto_approve_trusted", true)
        keepScreenOn = p.getBoolean("keep_screen_on", false)
        preferBuiltinSpeaker = p.getBoolean("prefer_builtin_speaker", true)
        stabilityProfile = StabilityProfile.fromId(p.getString("stability_profile", StabilityProfile.AUTOMATIC.id))
        operatingMode = OperatingMode.fromId(p.getString("operating_mode", OperatingMode.SYNCHRONIZED_CINEMA.id))
        enginePref = Receiver.EnginePreference.fromId(p.getString("engine_pref", Receiver.EnginePreference.AUTO.id))
        SpeakerService.stabilityProfile = stabilityProfile
        SpeakerService.operatingMode = operatingMode
        SpeakerService.operatingModeLabel = operatingMode.label
        SpeakerService.enginePreference = enginePref
        SpeakerService.preferBuiltinSpeaker = preferBuiltinSpeaker
        SpeakerService.trim = p.getInt("trim_ms", 0)
        SpeakerService.gain = p.getFloat("rear_gain", 0.75f)
        snapshot = SpeakerService.snapshot()
        applyKeepScreenFlag()
        refreshTrusted()
    }

    private fun applyKeepScreenFlag() {
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun refreshTrusted() {
        trustedList = TrustedComputers.all(this)
    }

    private fun startDiscovery() {
        if (nearby != null) return
        discoveryError = null
        nearby = Nearby(
            object : Nearby.Events {
                override fun offer(host: String, code: String, fingerprint: String) {
                    runOnUiThread {
                        rememberOffer = true
                        pendingOffer = OfferState(host, code, fingerprint)
                    }
                }

                override fun connect(ip: String, ticket: String, name: String, fingerprint: String) {
                    runOnUiThread {
                        pendingOffer = null
                        launchSpeakerService(
                            ip = ip,
                            ticket = ticket,
                            name = name,
                            fingerprint = fingerprint,
                            remember = rememberOffer,
                            network = null
                        )
                    }
                }

                override fun error(msg: String) {
                    runOnUiThread {
                        discoveryError = msg
                    }
                }
            },
            deviceName,
            Nearby.TrustCheck { fp ->
                TrustedComputers.isAutoApprove(this@MainActivity, fp)
            }
        )
    }

    private fun stopDiscovery() {
        nearby?.close()
        nearby = null
        pendingOffer = null
    }

    private fun setDiscoverableEnabled(enabled: Boolean) {
        discoverable = enabled
        prefs().edit().putBoolean("discoverable_default", enabled).apply()
        if (enabled) startDiscovery() else stopDiscovery()
    }

    private fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= 31) {
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun enableBluetoothListener(enabled: Boolean) {
        btDiscoverable = enabled
        prefs().edit().putBoolean("bt_discoverable", enabled).apply()
        if (!enabled) {
            btServer?.close()
            btServer = null
            btStatusText = null
            return
        }
        if (!hasBluetoothPermissions()) {
            if (Build.VERSION.SDK_INT >= 31) {
                btPermLauncher.launch(
                    arrayOf(
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_SCAN,
                        Manifest.permission.BLUETOOTH_ADVERTISE
                    )
                )
            }
            return
        }
        startBluetoothServer()
    }

    private fun startBluetoothServer() {
        if (btServer != null) return
        btServer = BluetoothServer(
            object : BluetoothServer.Events {
                override fun offerBluetooth(hostName: String, code: String, fingerprint: String) {
                    runOnUiThread {
                        rememberOffer = true
                        pendingOffer = OfferState(hostName, code, fingerprint, isBluetooth = true)
                    }
                }

                override fun connectBluetooth(
                    transport: online.shardul.surroundlink.transport.BluetoothAudioTransport,
                    hostName: String,
                    fingerprint: String,
                    opMode: String
                ) {
                    runOnUiThread {
                        pendingOffer = null
                        ensureNotificationPermission()
                        SpeakerService.pendingBluetoothTransport = transport
                        val i = Intent(this@MainActivity, SpeakerService::class.java).apply {
                            putExtra("name", hostName)
                            putExtra("trust", fingerprint)
                            putExtra("remember", rememberOffer)
                            putExtra("bluetooth", true)
                            putExtra("op_mode", opMode)
                        }
                        startForegroundService(i)
                    }
                }

                override fun status(msg: String) {
                    runOnUiThread {
                        btStatusText = msg
                    }
                }
            },
            deviceName,
            Nearby.TrustCheck { fp -> TrustedComputers.isAutoApprove(this@MainActivity, fp) }
        )
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun launchSpeakerService(
        ip: String,
        ticket: String,
        name: String,
        fingerprint: String,
        remember: Boolean,
        network: Network?
    ) {
        ensureNotificationPermission()
        SpeakerService.pendingNetwork = network
        val i = Intent(this, SpeakerService::class.java).apply {
            putExtra("address", ip.trim())
            putExtra("ticket", ticket.trim())
            putExtra("name", name.ifBlank { ip.trim() })
            putExtra("trust", fingerprint)
            putExtra("remember", remember)
        }
        startForegroundService(i)
    }

    private fun disconnectSpeaker() {
        startService(Intent(this, SpeakerService::class.java).setAction(SpeakerService.END))
        releasePrivateNetwork()
    }

    private fun releasePrivateNetwork() {
        wifiCallback?.let { cb ->
            try {
                cm?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
            }
        }
        wifiCallback = null
    }

    private fun connectViaPrivateWifi(ssid: String, pass: String, ip: String, ticket: String) {
        val perm = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
            pendingWifiJoin = { connectViaPrivateWifi(ssid, pass, ip, ticket) }
            wifiPermLauncher.launch(perm)
            return
        }
        releasePrivateNetwork()
        val spec = WifiNetworkSpecifier.Builder()
            .setSsid(ssid)
            .setWpa2Passphrase(pass)
            .build()
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(spec)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runOnUiThread {
                    launchSpeakerService(ip, ticket, "Private Wi-Fi Host", "", false, network)
                }
            }

            override fun onUnavailable() {
                runOnUiThread {
                    discoveryError = "Private Wi-Fi network unavailable or declined."
                }
            }

            override fun onLost(network: Network) {
                runOnUiThread {
                    disconnectSpeaker()
                }
            }
        }
        wifiCallback = cb
        cm?.requestNetwork(req, cb, 30000)
    }

    override fun onDestroy() {
        SpeakerService.listener = null
        nearby?.close()
        nearby = null
        btServer?.close()
        btServer = null
        if (!SpeakerService.active) {
            releasePrivateNetwork()
        }
        super.onDestroy()
    }

    // ---------------- UI ----------------

    @Composable
    private fun SurroundLinkApp() {
        Scaffold(
            containerColor = BgMain,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = { BottomNavBar() }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgMain)
                    .statusBarsPadding()
                    .padding(padding)
            ) {
                when (currentTab) {
                    0 -> HomeScreen()
                    1 -> DevicesScreen()
                    else -> SettingsScreen()
                }
            }
        }

        pendingOffer?.let { offer ->
            ApprovalDialog(
                offer = offer,
                remember = rememberOffer,
                onRememberChange = { rememberOffer = it },
                onApprove = {
                    if (offer.isBluetooth) btServer?.approve() else nearby?.approve()
                    pendingOffer = null
                },
                onReject = {
                    if (offer.isBluetooth) btServer?.reject() else nearby?.reject()
                    pendingOffer = null
                }
            )
        }

        if (showManualSheet) {
            ManualConnectionSheet(
                onDismiss = { showManualSheet = false },
                onConnectCurrent = { ip, ticket ->
                    showManualSheet = false
                    launchSpeakerService(ip, ticket, "Manual Host", "", false, null)
                },
                onConnectPrivate = { ssid, pass, ip, ticket ->
                    showManualSheet = false
                    connectViaPrivateWifi(ssid, pass, ip, ticket)
                }
            )
        }

        if (showCalibrationSheet) {
            CalibrationSheet(
                requestedMs = snapshot.trimMs,
                effectiveMs = snapshot.effectiveDelayMs,
                adjusting = snapshot.adjusting,
                clamped = snapshot.clamped,
                bufferMs = snapshot.bufferOccupancyMs,
                targetBufferMs = snapshot.targetBufferMs,
                onTrimChange = { ms ->
                    SpeakerService.updateTrim(ms)
                    prefs().edit().putInt("trim_ms", ms).apply()
                },
                onDismiss = { showCalibrationSheet = false }
            )
        }
    }

    @Composable
    private fun BottomNavBar() {
        Surface(
            color = BgSecondary,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                NavItem("Home", selected = currentTab == 0, iconKind = 0) { currentTab = 0 }
                NavItem("Devices", selected = currentTab == 1, iconKind = 1) { currentTab = 1 }
                NavItem("Settings", selected = currentTab == 2, iconKind = 2) { currentTab = 2 }
            }
        }
    }

    @Composable
    private fun NavItem(label: String, selected: Boolean, iconKind: Int, onClick: () -> Unit) {
        val tint = if (selected) Accent else TextSecondary
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                val stroke = 2.dp.toPx()
                when (iconKind) {
                    0 -> {
                        // Speaker waves icon
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(size.width * 0.22f, size.height * 0.14f),
                            size = Size(size.width * 0.56f, size.height * 0.72f),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(width = stroke)
                        )
                        drawCircle(color = tint, radius = size.minDimension * 0.14f, center = center)
                    }
                    1 -> {
                        // Linked devices icon
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(size.width * 0.1f, size.height * 0.2f),
                            size = Size(size.width * 0.52f, size.height * 0.42f),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            style = Stroke(width = stroke)
                        )
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(size.width * 0.58f, size.height * 0.36f),
                            size = Size(size.width * 0.32f, size.height * 0.48f),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            style = Stroke(width = stroke)
                        )
                    }
                    else -> {
                        // Settings sliders icon
                        val y1 = size.height * 0.3f
                        val y2 = size.height * 0.7f
                        drawLine(tint, Offset(size.width * 0.15f, y1), Offset(size.width * 0.85f, y1), stroke, StrokeCap.Round)
                        drawCircle(tint, radius = 3.dp.toPx(), center = Offset(size.width * 0.65f, y1))
                        drawLine(tint, Offset(size.width * 0.15f, y2), Offset(size.width * 0.85f, y2), stroke, StrokeCap.Round)
                        drawCircle(tint, radius = 3.dp.toPx(), center = Offset(size.width * 0.35f, y2))
                    }
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                color = tint,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }

    @Composable
    private fun BrandHeader(statusText: String, statusColor: Color) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = BgElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.size(38.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                        val w = size.width / 7f
                        val bars = listOf(0.45f, 0.9f, 0.55f, 1.0f, 0.5f)
                        bars.forEachIndexed { idx, h ->
                            val x = idx * (w * 1.45f)
                            val bh = size.height * h
                            val y = (size.height - bh) / 2f
                            drawRoundRect(
                                color = if (idx % 2 == 1) Accent else AccentActive,
                                topLeft = Offset(x, y),
                                size = Size(w, bh),
                                cornerRadius = CornerRadius(w / 2f, w / 2f)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("SurroundLink", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("by STC · Rear Speaker", color = TextSecondary, fontSize = 12.sp)
                }
            }
            Surface(
                color = BgElevated,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, BorderColor)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(statusText, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    @Composable
    private fun HomeScreen() {
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            if (snapshot.active) {
                ActiveSpeakerView()
            } else {
                DisconnectedHomeView()
            }
        }
    }

    @Composable
    private fun DisconnectedHomeView() {
        val pillText = if (discoverable) "Discoverable" else "Paused"
        val pillColor = if (discoverable) Accent else TextSecondary
        BrandHeader(statusText = pillText, statusColor = pillColor)

        Spacer(modifier = Modifier.height(22.dp))

        // Discovery Radar Stage
        Surface(
            color = BgSecondary,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DiscoveryRadar(active = discoverable)
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (discoverable) "Ready for Windows host" else "Discovery paused",
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (discoverable) {
                        "Open SurroundLink on your laptop, select this network, and click Find speakers. Device name: $deviceName"
                    } else {
                        "Turn on Discoverable so your Windows laptop can send a connection request."
                    },
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgElevated)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Discoverable", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("Visible on local Wi-Fi or hotspot", color = TextSecondary, fontSize = 12.sp)
                    }
                    Switch(
                        checked = discoverable,
                        onCheckedChange = { setDiscoverableEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgMain,
                            checkedTrackColor = Accent,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = BgSecondary
                        )
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgElevated)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Bluetooth mode", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            btStatusText ?: "Direct RFCOMM link without Wi-Fi/hotspot",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = btDiscoverable,
                        onCheckedChange = { enableBluetoothListener(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgMain,
                            checkedTrackColor = Accent,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = BgSecondary
                        )
                    )
                }
            }
        }

        AnimatedVisibility(visible = discoveryError != null || snapshot.phase == "Error") {
            Surface(
                color = Color(0xFF2B1C20),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Danger.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
            ) {
                Text(
                    text = discoveryError ?: snapshot.statusText,
                    color = Danger,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        if (trustedList.isNotEmpty()) {
            Text("Trusted computers", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))
            trustedList.take(2).forEach { computer ->
                SectionSurface(modifier = Modifier.padding(bottom = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(computer.name, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                            val whenText = if (computer.lastConnectedMs > 0) {
                                DateUtils.getRelativeTimeSpanString(computer.lastConnectedMs).toString()
                            } else "Paired"
                            Text(
                                text = "${computer.lastIp.ifBlank { "Local network" }} · $whenText",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            text = if (computer.autoApprove) "Auto" else "Prompt",
                            color = Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        OutlinedButton(
            onClick = { showManualSheet = true },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, BorderColor),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Manual or private Wi-Fi connection", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Spacer(modifier = Modifier.height(14.dp))
        SectionSurface {
            Text("Router-free Phone Hotspot tip", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Turn on Mobile Hotspot on this Galaxy, connect your laptop to it, keep Discoverable enabled here, and click Find speakers on Windows.",
                color = TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }
    }

    @Composable
    private fun DiscoveryRadar(active: Boolean) {
        val pulse = if (active) {
            val trans = rememberInfiniteTransition(label = "radar")
            val progress by trans.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(2200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "pulse"
            )
            progress
        } else 0f

        Canvas(
            modifier = Modifier
                .size(136.dp)
                .semantics { contentDescription = if (active) "Discoverable radar active" else "Discovery paused" }
        ) {
            val rMax = size.minDimension / 2f
            drawCircle(color = BorderColor, radius = rMax * 0.92f, style = Stroke(1.5.dp.toPx()))
            drawCircle(color = BorderColor.copy(alpha = 0.6f), radius = rMax * 0.62f, style = Stroke(1.2.dp.toPx()))
            if (active) {
                val ringR = rMax * (0.28f + 0.64f * pulse)
                val alpha = (1f - pulse) * 0.55f
                drawCircle(color = Accent.copy(alpha = alpha), radius = ringR, style = Stroke(2.dp.toPx()))
            }
            // Phone silhouette in center
            val pw = 24.dp.toPx()
            val ph = 40.dp.toPx()
            drawRoundRect(
                color = BgElevated,
                topLeft = Offset(center.x - pw / 2f, center.y - ph / 2f),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            drawRoundRect(
                color = if (active) Accent else TextSecondary,
                topLeft = Offset(center.x - pw / 2f, center.y - ph / 2f),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(2.dp.toPx())
            )
            drawCircle(
                color = if (active) Accent else TextSecondary,
                radius = 2.5.dp.toPx(),
                center = Offset(center.x, center.y - ph * 0.25f)
            )
        }
    }

    @Composable
    private fun ActiveSpeakerView() {
        val phaseColor = when (snapshot.phase) {
            "Playing" -> AccentActive
            "Error" -> Danger
            "Connecting", "Authenticating", "Synchronizing", "Prebuffering", "Adjusting synchronization" -> Amber
            else -> Accent
        }
        BrandHeader(statusText = snapshot.phase, statusColor = phaseColor)
        Spacer(modifier = Modifier.height(18.dp))

        // Active Speaker Stage with real PCM-derived ring
        val smoothPeak by animateFloatAsState(
            targetValue = if (snapshot.muted) 0f else (snapshot.peak * 2.2f).coerceIn(0f, 1f),
            animationSpec = tween(120),
            label = "pcmPeak"
        )

        Surface(
            color = BgSecondary,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Canvas(
                    modifier = Modifier
                        .size(144.dp)
                        .semantics { contentDescription = "Active rear speaker level indicator" }
                ) {
                    val baseR = size.minDimension * 0.25f
                    val outerR = baseR + size.minDimension * 0.22f * smoothPeak
                    drawCircle(
                        color = Accent.copy(alpha = 0.14f + 0.28f * smoothPeak),
                        radius = outerR
                    )
                    drawCircle(
                        color = if (snapshot.muted) TextSecondary else Accent,
                        radius = baseR,
                        style = Stroke(2.5.dp.toPx())
                    )
                    val w = 22.dp.toPx()
                    val h = 36.dp.toPx()
                    drawRoundRect(
                        color = BgElevated,
                        topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                    drawRoundRect(
                        color = if (snapshot.muted) TextSecondary else Accent,
                        topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                        style = Stroke(2.dp.toPx())
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = snapshot.host.ifBlank { "Windows Computer" },
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Assigned role: Rear speaker · ${if (snapshot.muted) "Muted" else snapshot.statusText}",
                    color = TextSecondary,
                    fontSize = 12.5.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Volume & Mute card
        SectionSurface {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Rear speaker volume", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (snapshot.muted) "Muted" else "${(snapshot.gain * 100).roundToInt()}%",
                    color = if (snapshot.muted) Amber else Accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Slider(
                value = snapshot.gain,
                onValueChange = { g ->
                    SpeakerService.updateVolume(g, snapshot.muted)
                    prefs().edit().putFloat("rear_gain", g).apply()
                },
                colors = SliderDefaults.colors(
                    thumbColor = Accent,
                    activeTrackColor = AccentActive,
                    inactiveTrackColor = BgElevated
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { SpeakerService.updateVolume(snapshot.gain, !snapshot.muted) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (snapshot.muted) Amber else BorderColor),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = if (snapshot.muted) Amber else TextPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                ) {
                    Text(if (snapshot.muted) "Unmute" else "Mute", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showCalibrationSheet = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                ) {
                    Text("Delay (${snapshot.trimMs} ms)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Live connection quality strip
        SectionSurface {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Stream quality", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(snapshot.operatingModeLabel, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${snapshot.transportLabel} · ${snapshot.backendLabel}",
                color = TextSecondary,
                fontSize = 11.5.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell("Est. Rear", if (snapshot.estTotalRearMs > 0) "${snapshot.estTotalRearMs.roundToInt()} ms" else "—")
                MetricCell("Buffer", "${snapshot.bufferOccupancyMs}/${snapshot.targetBufferMs} ms")
                MetricCell("HW Lat", "${snapshot.hardwareLatencyMs.roundToInt()} ms")
                MetricCell("Underruns", "${snapshot.underruns}")
            }
            if (snapshot.controlledFront) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = String.format(
                        Locale.ROOT,
                        "Controlled sync active · Front HW %.0f ms + Comp delay %.0f ms",
                        snapshot.frontHwLatencyMs,
                        snapshot.frontDelayMs
                    ),
                    color = AccentActive,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = { disconnectSpeaker() },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF332024), contentColor = Danger),
            border = BorderStroke(1.dp, Danger.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text("Disconnect rear speaker", fontWeight = FontWeight.SemiBold)
        }
    }

    @Composable
    private fun MetricCell(label: String, value: String) {
        Column(horizontalAlignment = Alignment.Start) {
            Text(label, color = TextSecondary, fontSize = 11.5.sp)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    @Composable
    private fun DevicesScreen() {
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text("Devices", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text("Manage trusted computers and fallback connections", color = TextSecondary, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(18.dp))

            if (snapshot.active) {
                SectionSurface(modifier = Modifier.padding(bottom = 16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ACTIVE CONNECTION", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(snapshot.host, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("${snapshot.phase} · ${snapshot.hostIp}", color = TextSecondary, fontSize = 12.5.sp)
                        }
                        TextButton(onClick = { disconnectSpeaker() }) {
                            Text("Disconnect", color = Danger)
                        }
                    }
                }
            }

            Text("Trusted Windows computers", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))
            if (trustedList.isEmpty()) {
                SectionSurface(modifier = Modifier.padding(bottom = 16.dp)) {
                    Text(
                        "No trusted computers saved yet. Approve a connection request with \"Remember this computer\" enabled.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            } else {
                trustedList.forEach { c ->
                    SectionSurface(modifier = Modifier.padding(bottom = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "ID ${c.fingerprint.take(8)} · ${c.lastIp.ifBlank { "LAN" }}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            TextButton(
                                onClick = {
                                    TrustedComputers.remove(this@MainActivity, c.fingerprint)
                                    refreshTrusted()
                                }
                            ) {
                                Text("Forget", color = Danger)
                            }
                        }
                        HorizontalDivider(color = BorderColor, modifier = Modifier.padding(vertical = 8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Auto-approve requests from this PC", color = TextSecondary, fontSize = 13.sp)
                            Switch(
                                checked = c.autoApprove,
                                onCheckedChange = { checked ->
                                    TrustedComputers.setAutoApprove(this@MainActivity, c.fingerprint, checked)
                                    refreshTrusted()
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = BgMain, checkedTrackColor = Accent)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("Connection modes", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))
            SectionSurface {
                Text("1. Phone Hotspot (router-free)", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("Enable Android Mobile Hotspot, connect your laptop to it, and pair automatically.", color = TextSecondary, fontSize = 12.5.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Text("2. Shared Wi-Fi / Laptop Hotspot", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("Ensure both devices share the same network and Discoverable is active on Home.", color = TextSecondary, fontSize = 12.5.sp)
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { showManualSheet = true },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = BgMain),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Text("Manual IP / Private Wi-Fi connect", fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text("Settings", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text("Speaker identity, background playback & diagnostics", color = TextSecondary, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(18.dp))

            SectionSurface(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("Device name", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { v ->
                        deviceName = v.take(60)
                        prefs().edit().putString("device_name", deviceName).apply()
                        nearby?.setDeviceName(deviceName)
                        btServer?.setDeviceName(deviceName)
                    },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            SectionSurface(modifier = Modifier.padding(bottom = 14.dp)) {
                SettingToggleRow(
                    title = "Discoverable on launch",
                    subtitle = "Allow Windows hosts on the same network to find this phone",
                    checked = discoverable,
                    onCheckedChange = { setDiscoverableEnabled(it) }
                )
                HorizontalDivider(color = BorderColor, modifier = Modifier.padding(vertical = 10.dp))
                SettingToggleRow(
                    title = "Auto-approve trusted computers",
                    subtitle = "Skip the approval prompt for remembered Windows identities",
                    checked = autoApproveTrusted,
                    onCheckedChange = { checked ->
                        autoApproveTrusted = checked
                        prefs().edit().putBoolean("auto_approve_trusted", checked).apply()
                    }
                )
                HorizontalDivider(color = BorderColor, modifier = Modifier.padding(vertical = 10.dp))
                SettingToggleRow(
                    title = "Keep screen awake while open",
                    subtitle = "Background playback continues even with screen locked",
                    checked = keepScreenOn,
                    onCheckedChange = { checked ->
                        keepScreenOn = checked
                        prefs().edit().putBoolean("keep_screen_on", checked).apply()
                        applyKeepScreenFlag()
                    }
                )
                HorizontalDivider(color = BorderColor, modifier = Modifier.padding(vertical = 10.dp))
                SettingToggleRow(
                    title = "Prefer phone loudspeaker",
                    subtitle = "Bypass connected Bluetooth headsets so this phone acts as rear speaker",
                    checked = preferBuiltinSpeaker,
                    onCheckedChange = { checked ->
                        preferBuiltinSpeaker = checked
                        prefs().edit().putBoolean("prefer_builtin_speaker", checked).apply()
                        SpeakerService.updatePreferSpeaker(checked)
                    }
                )
            }

            SectionSurface(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("Real-time operating mode", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Configures actual transport negotiation, frame duration, and low-latency buffer targets.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                OperatingMode.values().forEach { mode ->
                    val selected = operatingMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) BgElevated else Color.Transparent)
                            .border(1.dp, if (selected) Accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable {
                                operatingMode = mode
                                prefs().edit().putString("operating_mode", mode.id).apply()
                                SpeakerService.updateOperatingMode(mode)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(mode.label, color = if (selected) Accent else TextPrimary, fontSize = 13.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                            Text(mode.description, color = TextSecondary, fontSize = 11.5.sp)
                        }
                        Text(if (selected) "Active" else "${mode.initialBufferMs} ms", color = if (selected) Accent else TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            SectionSurface(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("Android audio engine", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Select native Oboe/AAudio callback rendering or low-latency/compatibility AudioTrack.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Receiver.EnginePreference.values().forEach { ep ->
                    val selected = enginePref == ep
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) BgElevated else Color.Transparent)
                            .border(1.dp, if (selected) Accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable {
                                enginePref = ep
                                prefs().edit().putString("engine_pref", ep.id).apply()
                                SpeakerService.updateEnginePreference(ep)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(ep.label, color = if (selected) Accent else TextPrimary, fontSize = 13.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                        Text(if (selected) "Selected" else "", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            SectionSurface(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("Background playback & calibration", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "SurroundLink runs as a mediaPlayback foreground service with a partial CPU wake lock and low-latency Wi-Fi lock so audio continues when you lock your screen.",
                    color = TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { ensureNotificationPermission() },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderColor),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Notifications")
                    }
                    OutlinedButton(
                        onClick = { showCalibrationSheet = true },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderColor),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Delay (${snapshot.trimMs} ms)")
                    }
                }
            }

            SectionSurface(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("Playback stability", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Choose how much wireless jitter buffering SurroundLink maintains. Larger buffers prevent stuttering at the cost of higher latency.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                StabilityProfile.values().forEach { prof ->
                    val selected = stabilityProfile == prof
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) BgElevated else Color.Transparent)
                            .border(
                                width = 1.dp,
                                color = if (selected) Accent else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                stabilityProfile = prof
                                prefs().edit().putString("stability_profile", prof.id).apply()
                                SpeakerService.updateStabilityProfile(prof)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                prof.label,
                                color = if (selected) Accent else TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                            Text(prof.description, color = TextSecondary, fontSize = 11.5.sp)
                        }
                        Text(
                            if (selected) "Active" else "${prof.initialTargetMs} ms",
                            color = if (selected) Accent else TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            SectionSurface(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("Diagnostics", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                Text("State: ${snapshot.phase} · Mode: ${snapshot.operatingModeLabel}", color = TextSecondary, fontSize = 12.5.sp)
                Text("Transport: ${snapshot.transportLabel}", color = TextSecondary, fontSize = 12.5.sp)
                Text("Backend: ${snapshot.backendLabel}", color = TextSecondary, fontSize = 12.5.sp)
                Text(
                    String.format(
                        Locale.ROOT,
                        "Hardware latency: %.1f ms · Est. total rear: %.1f ms",
                        snapshot.hardwareLatencyMs,
                        snapshot.estTotalRearMs
                    ),
                    color = TextSecondary,
                    fontSize = 12.5.sp
                )
                Text("Ring buffer: ${snapshot.bufferOccupancyMs}/${snapshot.targetBufferMs} ms · Overflows: ${snapshot.overflows}", color = TextSecondary, fontSize = 12.5.sp)
                Text("Frames: ${snapshot.frames} · Loss: ${snapshot.packetLoss} · OOO: ${snapshot.outOfOrder} · Late: ${snapshot.lateDrops}", color = TextSecondary, fontSize = 12.5.sp)
                Text("Concealed: ${snapshot.concealedFrames} · Underruns: ${snapshot.underruns} (${String.format(Locale.ROOT, "%.1f", snapshot.underrunsPerMin)}/min)", color = TextSecondary, fontSize = 12.5.sp)
                Text(
                    "Delay req/eff: ${snapshot.requestedDelayMs}/${snapshot.effectiveDelayMs} ms · Drift: ${snapshot.driftPpm} ppm (${String.format(Locale.ROOT, "%.4f", snapshot.playbackRate)}x)",
                    color = TextSecondary,
                    fontSize = 12.5.sp
                )
                Text(
                    "Clock offset: ${snapshot.clockOffsetUs} µs · RTT: ${String.format(Locale.ROOT, "%.2f", snapshot.rttMs)} ms · Jitter: ${snapshot.jitterMs} ms",
                    color = TextSecondary,
                    fontSize = 12.5.sp
                )
            }

            SectionSurface {
                Text("About SurroundLink by STC", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Version 0.3.0 · Real-time cross-device surround audio.\nOboe/AAudio · Encrypted UDP AES-GCM · Opus · Bluetooth RFCOMM.\nTLS 1.2+ pinned session · RSA-2048 identity · No cloud relay.\n© 2026 STC — Shardul Technologies Corporation.",
                    color = TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }

    @Composable
    private fun SettingToggleRow(
        title: String,
        subtitle: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = TextSecondary, fontSize = 12.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedThumbColor = BgMain, checkedTrackColor = Accent)
            )
        }
    }

    @Composable
    private fun ApprovalDialog(
        offer: OfferState,
        remember: Boolean,
        onRememberChange: (Boolean) -> Unit,
        onApprove: () -> Unit,
        onReject: () -> Unit
    ) {
        val formattedCode = if (offer.code.length >= 8) {
            "${offer.code.substring(0, 4)} · ${offer.code.substring(4, 8)}"
        } else offer.code

        AlertDialog(
            onDismissRequest = onReject,
            containerColor = BgSecondary,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = {
                Text("Connection request", fontWeight = FontWeight.SemiBold)
            },
            text = {
                Column {
                    // Laptop -> Phone mini diagram
                    Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                        val cy = size.height / 2f
                        drawRoundRect(
                            color = Accent,
                            topLeft = Offset(size.width * 0.16f, cy - 12.dp.toPx()),
                            size = Size(34.dp.toPx(), 22.dp.toPx()),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(2.dp.toPx())
                        )
                        drawLine(
                            color = BorderColor,
                            start = Offset(size.width * 0.36f, cy),
                            end = Offset(size.width * 0.64f, cy),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawRoundRect(
                            color = AccentActive,
                            topLeft = Offset(size.width * 0.72f, cy - 15.dp.toPx()),
                            size = Size(20.dp.toPx(), 30.dp.toPx()),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(2.dp.toPx())
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${offer.host} wants to use this phone as a Rear Speaker.",
                        color = TextPrimary,
                        fontSize = 14.5.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = BgElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("VERIFICATION CODE", color = TextSecondary, fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = formattedCode,
                                color = Accent,
                                fontSize = 24.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onRememberChange(!remember) }
                    ) {
                        Checkbox(
                            checked = remember,
                            onCheckedChange = onRememberChange,
                            colors = CheckboxDefaults.colors(checkedColor = Accent, checkmarkColor = BgMain)
                        )
                        Text("Remember this computer", color = TextPrimary, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onApprove,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = BgMain)
                ) {
                    Text("Approve", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onReject) {
                    Text("Decline", color = Danger)
                }
            }
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun ManualConnectionSheet(
        onDismiss: () -> Unit,
        onConnectCurrent: (String, String) -> Unit,
        onConnectPrivate: (String, String, String, String) -> Unit
    ) {
        var ip by remember { mutableStateOf("") }
        var ticket by remember { mutableStateOf("") }
        var ssid by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var usePrivate by remember { mutableStateOf(false) }
        var localError by remember { mutableStateOf<String?>(null) }

        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = BgSecondary,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("Manual & fallback connection", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Use only when automatic discovery is unavailable on the current network.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("Laptop IPv4 address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = ticket,
                    onValueChange = { ticket = it },
                    label = { Text("Pairing ticket") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { usePrivate = !usePrivate }
                ) {
                    Checkbox(
                        checked = usePrivate,
                        onCheckedChange = { usePrivate = it },
                        colors = CheckboxDefaults.colors(checkedColor = Accent, checkmarkColor = BgMain)
                    )
                    Text("Join Windows private Wi-Fi SSID first", color = TextPrimary, fontSize = 13.sp)
                }
                if (usePrivate) {
                    OutlinedTextField(
                        value = ssid,
                        onValueChange = { ssid = it },
                        label = { Text("Private Wi-Fi SSID") },
                        singleLine = true,
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Wi-Fi password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                localError?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = Danger, fontSize = 12.5.sp)
                }
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        val cleanIp = ip.trim()
                        if (!Patterns.IP_ADDRESS.matcher(cleanIp).matches() || cleanIp.contains(":")) {
                            localError = "Enter a valid IPv4 address."
                            return@Button
                        }
                        if (ticket.trim().length < 20) {
                            localError = "Enter the pairing ticket shown on Windows."
                            return@Button
                        }
                        if (usePrivate) {
                            if (ssid.isBlank() || pass.length < 8) {
                                localError = "Enter the private Wi-Fi SSID and password."
                                return@Button
                            }
                            onConnectPrivate(ssid.trim(), pass, cleanIp, ticket.trim())
                        } else {
                            onConnectCurrent(cleanIp, ticket.trim())
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = BgMain),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(if (usePrivate) "Join private Wi-Fi & connect" else "Connect to laptop", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun CalibrationSheet(
        requestedMs: Int,
        effectiveMs: Int,
        adjusting: Boolean,
        clamped: Boolean,
        bufferMs: Int,
        targetBufferMs: Int,
        onTrimChange: (Int) -> Unit,
        onDismiss: () -> Unit
    ) {
        var draftTrim by remember(requestedMs) { mutableFloatStateOf(requestedMs.toFloat()) }
        LaunchedEffect(draftTrim) {
            val rounded = draftTrim.roundToInt()
            if (rounded != requestedMs) {
                kotlinx.coroutines.delay(120)
                onTrimChange(rounded)
            }
        }

        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = BgSecondary,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Rear delay calibration", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("${draftTrim.roundToInt()} ms", color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = buildString {
                        append("Effective: $effectiveMs ms · Buffer: $bufferMs/$targetBufferMs ms")
                        if (adjusting) append(" · Adjusting synchronization")
                    },
                    color = if (adjusting) Amber else AccentActive,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (clamped) {
                        "Negative delay cannot exceed safe jitter buffering in WASAPI loopback mode (clamped at $effectiveMs ms to prevent stuttering)."
                    } else {
                        "Adds delay buffer cleanly (+0 to +500 ms) or trims receiver buffer safely within the current stability profile (−500 to +500 ms range)."
                    },
                    color = if (clamped) Amber else TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Slider(
                    value = draftTrim,
                    onValueChange = { draftTrim = it },
                    onValueChangeFinished = { onTrimChange(draftTrim.roundToInt()) },
                    valueRange = -500f..500f,
                    colors = SliderDefaults.colors(
                        thumbColor = Accent,
                        activeTrackColor = AccentActive,
                        inactiveTrackColor = BgElevated
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-50, -10, -1, 1, 10, 50).forEach { step ->
                        OutlinedButton(
                            onClick = {
                                val next = (draftTrim.roundToInt() + step).coerceIn(-500, 500)
                                draftTrim = next.toFloat()
                                onTrimChange(next)
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderColor),
                            contentPadding = PaddingValues(horizontal = 0.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (step > 0) "+$step" else "$step", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        draftTrim = 0f
                        onTrimChange(0)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reset delay to 0 ms", color = Accent)
                }
            }
        }
    }

    @Composable
    private fun SectionSurface(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit
    ) {
        Surface(
            color = BgSecondary,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, BorderColor),
            modifier = modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), content = content)
        }
    }

    @Composable
    private fun fieldColors() = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Accent,
        unfocusedBorderColor = BorderColor,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = Accent,
        unfocusedLabelColor = TextSecondary,
        cursorColor = Accent
    )
}
