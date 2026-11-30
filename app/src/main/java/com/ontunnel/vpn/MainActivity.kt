package com.ontunnel.vpn

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

private enum class Screen { Home, Editor, Settings }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ── theme ──
    var themeMode by remember { mutableStateOf(Store.theme(context)) }
    val systemDark = isSystemInDarkTheme()
    Pal.dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }

    // ── state ──
    var servers by remember { mutableStateOf(Store.load(context)) }
    var selectedId by remember { mutableStateOf(Store.selectedId(context)) }
    var screen by remember { mutableStateOf(Screen.Home) }
    var editing by remember { mutableStateOf<Entry?>(null) }          // existing entry being edited
    var editorProfile by remember { mutableStateOf<Profile>(emptyMap()) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var isUpdating by remember { mutableStateOf(false) }
    var pendingConfig by remember { mutableStateOf<Pair<String, String>?>(null) }

    val status by TunnelState.status.collectAsState()
    val error by TunnelState.error.collectAsState()

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    fun saveServers(list: List<Entry>) {
        servers = list
        Store.save(context, list)
        if (list.none { it.id == selectedId }) {
            selectedId = list.firstOrNull()?.id.orEmpty()
            Store.setSelectedId(context, selectedId)
        }
    }

    fun select(id: String) {
        selectedId = id
        Store.setSelectedId(context, id)
    }

    // ── connect / disconnect ──
    fun startTunnel() {
        val (cfg, name) = pendingConfig ?: return
        pendingConfig = null
        val i = Intent(context, VpnTunnelService::class.java)
            .setAction(VpnTunnelService.ACTION_START)
            .putExtra(VpnTunnelService.EXTRA_CONFIG, cfg)
            .putExtra(VpnTunnelService.EXTRA_NAME, name)
        TunnelState.error.value = null
        TunnelState.status.value = VpnStatus.Connecting
        ContextCompat.startForegroundService(context, i)
    }

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) startTunnel()
        else {
            pendingConfig = null
            TunnelState.error.value = "VPN permission was denied"
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun disconnect() {
        TunnelState.status.value = VpnStatus.Disconnecting
        context.startService(Intent(context, VpnTunnelService::class.java).setAction(VpnTunnelService.ACTION_STOP))
    }

    fun connect() {
        val entry = servers.firstOrNull { it.id == selectedId }
        if (entry == null) {
            TunnelState.error.value = "Select or add a server first"
            return
        }
        val cfg = try {
            entry.toConfig(Store.dns(context))
        } catch (e: Exception) {
            TunnelState.error.value = e.message ?: "Invalid server configuration"
            return
        }
        pendingConfig = cfg to entry.name
        val prep = VpnService.prepare(context)
        if (prep != null) vpnLauncher.launch(prep) else startTunnel()
    }

    fun toggle() {
        when (status) {
            VpnStatus.Disconnected -> connect()
            VpnStatus.Connected, VpnStatus.Connecting -> disconnect()
            else -> {}
        }
    }

    // ── import ──
    fun importText(text: String, group: String = "") {
        val (list, failed) = try {
            Importer.parseText(text, group)
        } catch (e: Exception) {
            toast(e.message ?: "Could not import")
            return
        }
        if (list.isEmpty()) {
            toast(if (failed > 0) "No valid servers found" else "Nothing to import")
            return
        }
        val old = if (group.isBlank()) servers else servers.filter { it.group != group }
        saveServers(old + list)
        if (selectedId.isBlank() || servers.none { it.id == selectedId }) select(list.first().id)
        toast("Added ${list.size} server(s)" + if (failed > 0) ", $failed skipped" else "")
    }

    fun importSubscription(url: String) {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            toast("Enter a valid http(s) URL"); return
        }
        scope.launch {
            isUpdating = true
            try {
                val body = Importer.decodeSubscription(Importer.fetchSubscription(u))
                importText(body, group = u)
            } catch (e: Exception) {
                toast(e.message ?: "Failed to download subscription")
            }
            isUpdating = false
        }
    }

    fun updateSubscriptions() {
        val groups = servers.map { it.group }.filter { it.isNotBlank() }.distinct()
        if (groups.isEmpty()) return
        scope.launch {
            isUpdating = true
            for (g in groups) {
                try {
                    val body = Importer.decodeSubscription(Importer.fetchSubscription(g))
                    importText(body, group = g)
                } catch (e: Exception) {
                    toast(e.message ?: "Failed to update subscription")
                }
            }
            isUpdating = false
        }
    }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isBlank()) { toast("Clipboard is empty"); return }
        if (text.trim().startsWith("http://") || text.trim().startsWith("https://")) {
            if (!text.trim().contains("\n") && !text.contains("@")) { importSubscription(text); return }
        }
        importText(text)
    }

    fun openEditor(entry: Entry?, profile: Profile) {
        editing = entry
        editorProfile = profile
        screen = Screen.Editor
    }

    fun saveEditor(profile: Profile): String? {
        return try {
            ProfileCodec.buildConfig(profile)           // validates every required field
            val existing = editing
            val entry = if (existing != null) existing.copy(profile = profile)
            else Entry(id = UUID.randomUUID().toString(), profile = profile)
            if (profile["name"].isNullOrBlank()) {
                // keep list readable even when no remarks were typed
            }
            val list = if (existing != null) servers.map { if (it.id == existing.id) entry else it } else servers + entry
            saveServers(list)
            if (existing == null) select(entry.id)
            screen = Screen.Home
            null
        } catch (e: Exception) {
            e.message ?: "Invalid configuration"
        }
    }

    val version = remember {
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "1.0"
        } catch (_: Exception) { "1.0" }
    }

    BackHandler(enabled = screen != Screen.Home) { screen = Screen.Home }

    MaterialTheme(colorScheme = appColorScheme(Pal.dark), shapes = AppShapes) {
        when (screen) {
            Screen.Editor -> EditorScreen(
                title = if (editing == null) "New server" else "Edit server",
                initial = editorProfile,
                onSave = { saveEditor(it) },
                onBack = { screen = Screen.Home }
            )
            else -> Scaffold(
                containerColor = Bg,
                topBar = {
                    CenterAlignedTopAppBar(
                        title = {
                            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                                if (screen == Screen.Home) {
                                    Icon(Icons.Default.Shield, null, tint = Accent, modifier = Modifier.padding(end = 8.dp))
                                }
                                Text(
                                    if (screen == Screen.Home) "ON Tunnel VPN" else "Settings",
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        },
                        navigationIcon = {
                            if (screen == Screen.Settings) {
                                IconButton(onClick = { screen = Screen.Home }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                                }
                            }
                        },
                        actions = {
                            if (screen == Screen.Home) {
                                IconButton(onClick = { screen = Screen.Settings }) {
                                    Icon(Icons.Default.Settings, "Settings")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = Color.Transparent,
                            titleContentColor = TextMain,
                            navigationIconContentColor = TextMain,
                            actionIconContentColor = TextMain
                        )
                    )
                }
            ) { padding ->
                if (screen == Screen.Settings) {
                    SettingsScreen(
                        themeMode = themeMode,
                        onTheme = { themeMode = it; Store.setTheme(context, it) },
                        dns = Store.dns(context),
                        onDns = { Store.setDns(context, it) },
                        version = version,
                        modifier = Modifier.padding(padding)
                    )
                } else {
                    HomeScreen(
                        status = status,
                        error = error,
                        servers = servers,
                        selectedId = selectedId,
                        onDismissError = { TunnelState.error.value = null },
                        onToggleConnect = { toggle() },
                        onSelect = { e ->
                            if (e.id != selectedId && (status == VpnStatus.Connected || status == VpnStatus.Connecting)) disconnect()
                            select(e.id)
                        },
                        onEdit = { e -> openEditor(e, e.profile) },
                        onCopy = { e -> copyToClipboard(context, "server", e.toLink()) },
                        onDuplicate = { e ->
                            val p = e.profile.toMutableMap()
                            p["name"] = e.name + " copy"
                            saveServers(servers + e.copy(id = UUID.randomUUID().toString(), profile = p, group = ""))
                        },
                        onDelete = { e -> saveServers(servers.filter { it.id != e.id }) },
                        onAuto = { pings ->
                            val best = servers.filter { (pings[it.id] ?: -1) > 0 }.minByOrNull { pings[it.id] ?: Int.MAX_VALUE }
                            if (best == null) toast("Run the latency test first (⚡)") else select(best.id)
                        },
                        onRandom = { servers.randomOrNull()?.let { select(it.id) } },
                        onAdd = { showAddSheet = true },
                        onUpdateSubscriptions = { updateSubscriptions() },
                        isUpdating = isUpdating,
                        hasSubscriptions = servers.any { it.group.isNotBlank() },
                        modifier = Modifier.padding(padding)
                    )
                }
            }
        }

        if (showAddSheet) {
            AddSheet(
                onDismiss = { showAddSheet = false },
                onPaste = { showAddSheet = false; pasteFromClipboard() },
                onEnterText = { showAddSheet = false; showTextDialog = true },
                onSubscription = { showAddSheet = false; showSubDialog = true },
                onCreate = { p ->
                    showAddSheet = false
                    openEditor(null, Protocols.defaults(p))
                }
            )
        }
        if (showTextDialog) {
            TextInputDialog(
                title = "Enter link or JSON", label = "vmess:// vless:// trojan:// ss:// … or JSON",
                singleLine = false, confirm = "Import",
                onDismiss = { showTextDialog = false },
                onConfirm = { showTextDialog = false; importText(it) }
            )
        }
        if (showSubDialog) {
            TextInputDialog(
                title = "Subscription URL", label = "https://…",
                singleLine = true, confirm = "Download",
                onDismiss = { showSubDialog = false },
                onConfirm = { showSubDialog = false; importSubscription(it) }
            )
        }
    }
}
