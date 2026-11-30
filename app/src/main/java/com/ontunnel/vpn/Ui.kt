package com.ontunnel.vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.TrafficStats
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale

// ───────────────────────── helpers ─────────────────────────

internal fun formatElapsed(totalSeconds: Long): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

private fun formatSpeed(bytesPerSec: Long): String {
    val b = bytesPerSec.toDouble()
    return when {
        b >= 1_048_576 -> String.format(Locale.US, "%.1f MB/s", b / 1_048_576)
        b >= 1024 -> String.format(Locale.US, "%.0f KB/s", b / 1024)
        else -> "$bytesPerSec B/s"
    }
}

private fun formatTotal(bytes: Long): String {
    val b = bytes.toDouble()
    return when {
        b >= 1_073_741_824 -> String.format(Locale.US, "%.2f GB", b / 1_073_741_824)
        b >= 1_048_576 -> String.format(Locale.US, "%.1f MB", b / 1_048_576)
        b >= 1024 -> String.format(Locale.US, "%.0f KB", b / 1024)
        else -> "$bytes B"
    }
}

/** "🇺🇸 Server 1" -> ("🇺🇸", "Server 1"). Flag is empty when the name has no leading flag emoji. */
internal fun splitFlag(name: String): Pair<String, String> {
    val t = name.trim()
    if (t.isEmpty()) return "" to t
    val cp1 = t.codePointAt(0)
    val len1 = Character.charCount(cp1)
    if (cp1 in 0x1F1E6..0x1F1FF && t.length > len1) {
        val cp2 = t.codePointAt(len1)
        if (cp2 in 0x1F1E6..0x1F1FF) {
            val end = len1 + Character.charCount(cp2)
            return t.substring(0, end) to t.substring(end).trim().ifEmpty { t }
        }
    }
    return "" to t
}

/** TCP connect time in ms, or null on failure / timeout. */
private suspend fun tcpPing(host: String, port: Int): Int? = withContext(Dispatchers.IO) {
    try {
        val t0 = System.nanoTime()
        java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, port), 3000) }
        ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun rememberElapsed(status: VpnStatus): Long {
    var elapsed by remember { mutableStateOf(0L) }
    LaunchedEffect(status) {
        elapsed = 0L
        if (status == VpnStatus.Connected) {
            while (true) {
                delay(1000)
                elapsed += 1
            }
        }
    }
    return elapsed
}

// ───────────────────────── building blocks ─────────────────────────

@Composable
private fun BadgeChip(text: String) {
    Text(
        text,
        color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Accent.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
private fun ActionChip(icon: ImageVector, text: String, active: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (active) Accent.copy(alpha = 0.22f) else SurfaceHigh)
            .border(1.dp, if (active) Accent else Color.Transparent, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SearchPill(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = TextMain, fontSize = 14.sp),
        cursorBrush = SolidColor(Accent),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(SurfaceC)
                    .border(1.dp, TextMuted.copy(alpha = 0.14f), RoundedCornerShape(21.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = TextMuted, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search servers", color = TextMuted, fontSize = 14.sp)
                    inner()
                }
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Default.Close, "Clear", tint = TextMuted,
                        modifier = Modifier.size(18.dp).clip(CircleShape).clickable { onChange("") }
                    )
                }
            }
        }
    )
}

@Composable
private fun ErrorCard(message: String, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RedErr.copy(alpha = 0.14f))
            .border(1.dp, RedErr.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(message, color = RedErr, fontSize = 13.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Dismiss", tint = RedErr) }
    }
}

/** Big centre connect button with halo + pulse rings. */
@Composable
private fun HeroConnect(status: VpnStatus, elapsed: Long, onClick: () -> Unit) {
    val active = status == VpnStatus.Connected || status == VpnStatus.Connecting
    val target = when (status) {
        VpnStatus.Connected -> GreenOk
        VpnStatus.Disconnected -> Accent
        else -> Amber
    }
    val color by animateColorAsState(target, label = "heroColor")
    val label = when (status) {
        VpnStatus.Connected -> "Connected"
        VpnStatus.Connecting -> "Connecting…"
        VpnStatus.Disconnecting -> "Disconnecting…"
        VpnStatus.Disconnected -> "Not connected"
    }
    val infinite = rememberInfiniteTransition(label = "heroPulse")
    val pulse by infinite.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "heroPulseValue"
    )
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val maxR = size.minDimension / 2f
                drawCircle(color.copy(alpha = 0.06f), radius = maxR * 0.98f)
                drawCircle(color.copy(alpha = 0.10f), radius = maxR * 0.80f)
                drawCircle(color.copy(alpha = 0.16f), radius = maxR * 0.62f)
                if (active) {
                    for (i in 0..1) {
                        val f = (pulse + i * 0.5f) % 1f
                        drawCircle(
                            color.copy(alpha = (1f - f) * 0.40f),
                            radius = maxR * (0.58f + 0.42f * f),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }
                }
            }
            Box(
                Modifier.size(150.dp)
                    .shadow(24.dp, CircleShape, ambientColor = color, spotColor = color)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.68f))))
                    .clickable(enabled = status != VpnStatus.Disconnecting, onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PowerSettingsNew, "Connect", tint = OnHero, modifier = Modifier.size(68.dp))
            }
            if (status == VpnStatus.Connecting || status == VpnStatus.Disconnecting) {
                CircularProgressIndicator(Modifier.size(172.dp), color = color, strokeWidth = 4.dp)
            }
        }
        Text(label, color = color, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        if (status == VpnStatus.Connected) {
            Text(formatElapsed(elapsed), color = TextMain, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        } else {
            Text("Tap the button to connect", color = TextMuted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ConnectFab(status: VpnStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val target = when (status) {
        VpnStatus.Connected -> RedErr
        VpnStatus.Disconnected -> Accent
        else -> Amber
    }
    val color by animateColorAsState(target, label = "fab")
    val text = when (status) {
        VpnStatus.Connected -> "Disconnect"
        VpnStatus.Connecting -> "Connecting"
        VpnStatus.Disconnecting -> "Stopping"
        VpnStatus.Disconnected -> "Connect"
    }
    Row(
        modifier.height(56.dp)
            .shadow(12.dp, RoundedCornerShape(28.dp), ambientColor = color, spotColor = color)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(listOf(color, color.copy(alpha = 0.78f))))
            .clickable(enabled = status != VpnStatus.Disconnecting, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (status) {
            VpnStatus.Connecting, VpnStatus.Disconnecting ->
                CircularProgressIndicator(Modifier.size(22.dp), color = OnHero, strokeWidth = 2.5.dp)
            VpnStatus.Connected -> Icon(Icons.Default.Stop, null, tint = OnHero, modifier = Modifier.size(26.dp))
            else -> Icon(Icons.Default.PlayArrow, null, tint = OnHero, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = OnHero, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatCard(icon: ImageVector, title: String, speed: String, total: String, tint: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.clip(shape).background(SurfaceC).border(1.dp, TextMuted.copy(alpha = 0.12f), shape).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = TextMuted, fontSize = 11.sp)
            Text(speed, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(total, color = TextMuted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun SelectedServerCard(selected: Entry?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val ft = remember(selected?.name) { splitFlag(selected?.name.orEmpty()) }
    Row(
        Modifier.fillMaxWidth().clip(shape).background(SurfaceC)
            .border(1.dp, Accent.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Accent.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
            if (ft.first.isNotEmpty()) Text(ft.first, fontSize = 24.sp)
            else Icon(Icons.Default.Public, null, tint = Accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Selected server", color = TextMuted, fontSize = 11.sp)
            Text(
                if (selected == null) "Choose a server" else ft.second,
                color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (selected != null) {
                Spacer(Modifier.height(3.dp))
                BadgeChip(selected.badge)
            }
        }
        Icon(Icons.Default.KeyboardArrowDown, "Change server", tint = Accent, modifier = Modifier.size(28.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerCard(
    entry: Entry,
    selected: Boolean,
    connected: Boolean,
    ping: Int?,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember(entry.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val ring = when {
        connected -> GreenOk
        selected -> Accent
        else -> TextMuted.copy(alpha = 0.14f)
    }
    val ft = remember(entry.name) { splitFlag(entry.name) }
    val ep = remember(entry.id, entry.profile, entry.rawJson) { entry.endpoint() }
        ?: entry.profile["address"]?.takeIf { it.isNotBlank() }?.let { it to (entry.profile["port"]?.toIntOrNull() ?: 0) }

    Box(Modifier.fillMaxWidth().combinedClickable(onClick = onSelect, onLongClick = { menu = true })) {
        Row(
            Modifier.fillMaxWidth().clip(shape)
                .background(
                    if (selected) Brush.horizontalGradient(listOf(Accent.copy(alpha = 0.20f), SurfaceHigh))
                    else Brush.horizontalGradient(listOf(SurfaceC, SurfaceC))
                )
                .border(BorderStroke(if (selected) 1.5.dp else 0.8.dp, ring), shape)
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background((if (connected) GreenOk else Accent).copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                if (ft.first.isNotEmpty()) Text(ft.first, fontSize = 22.sp)
                else Icon(Icons.Default.Public, null, tint = if (connected) GreenOk else Accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ft.second, color = TextMain, fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BadgeChip(entry.badge)
                    if (ep != null && ep.second > 0) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "${ep.first}:${ep.second}", color = TextMuted, fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (ping != null && ping != -2) {
                val pc = when {
                    ping < 0 -> RedErr
                    ping < 150 -> GreenOk
                    ping < 400 -> Amber
                    else -> RedErr
                }
                Text(
                    if (ping < 0) "Timeout" else "$ping ms",
                    color = pc, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(10.dp))
                        .background(pc.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            if (selected) {
                Box(
                    Modifier.padding(horizontal = 4.dp).size(22.dp).clip(CircleShape).background(if (connected) GreenOk else Accent),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Check, "Selected", tint = OnHero, modifier = Modifier.size(14.dp)) }
            }
            IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.MoreVert, "Actions", tint = TextMuted, modifier = Modifier.size(20.dp))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (entry.rawJson.isBlank()) {
                DropdownMenuItem(
                    text = { Text("Edit") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                    onClick = { menu = false; onEdit() }
                )
            }
            DropdownMenuItem(
                text = { Text(if (entry.rawJson.isBlank()) "Copy link" else "Copy JSON") },
                leadingIcon = { Icon(Icons.Default.Link, null) },
                onClick = { menu = false; onCopy() }
            )
            DropdownMenuItem(
                text = { Text("Duplicate") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                onClick = { menu = false; onDuplicate() }
            )
            DropdownMenuItem(
                text = { Text("Delete") }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = RedErr) },
                onClick = { menu = false; onDelete() }
            )
        }
    }
}

// ───────────────────────── home screen ─────────────────────────

@Composable
internal fun HomeScreen(
    status: VpnStatus,
    error: String?,
    servers: List<Entry>,
    selectedId: String,
    onDismissError: () -> Unit,
    onToggleConnect: () -> Unit,
    onSelect: (Entry) -> Unit,
    onEdit: (Entry) -> Unit,
    onCopy: (Entry) -> Unit,
    onDuplicate: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    onAuto: (Map<String, Int>) -> Unit,
    onRandom: () -> Unit,
    onAdd: () -> Unit,
    onUpdateSubscriptions: () -> Unit,
    isUpdating: Boolean,
    hasSubscriptions: Boolean,
    modifier: Modifier = Modifier
) {
    val elapsed = rememberElapsed(status)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var sortByPing by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    // ms; -1 = timeout / unreachable; -2 = not testable (UDP based or unknown)
    val pings = remember { mutableStateMapOf<String, Int>() }
    val selected = servers.firstOrNull { it.id == selectedId }

    // Live traffic of this app's own sockets (= real tunnel throughput)
    var rxSpeed by remember { mutableStateOf(0L) }
    var txSpeed by remember { mutableStateOf(0L) }
    var rxTotal by remember { mutableStateOf(0L) }
    var txTotal by remember { mutableStateOf(0L) }
    LaunchedEffect(status) {
        rxSpeed = 0L; txSpeed = 0L; rxTotal = 0L; txTotal = 0L
        if (status == VpnStatus.Connected) {
            val uid = android.os.Process.myUid()
            var lastRx = TrafficStats.getUidRxBytes(uid)
            var lastTx = TrafficStats.getUidTxBytes(uid)
            while (true) {
                delay(1000)
                val rx = TrafficStats.getUidRxBytes(uid)
                val tx = TrafficStats.getUidTxBytes(uid)
                if (rx >= 0 && lastRx >= 0) { rxSpeed = (rx - lastRx).coerceAtLeast(0L); rxTotal += rxSpeed }
                if (tx >= 0 && lastTx >= 0) { txSpeed = (tx - lastTx).coerceAtLeast(0L); txTotal += txSpeed }
                lastRx = rx
                lastTx = tx
            }
        }
    }

    fun testAll() {
        if (testing || servers.isEmpty()) return
        val snapshot = servers
        scope.launch {
            testing = true
            val gate = Semaphore(8)
            coroutineScope {
                snapshot.map { e ->
                    async {
                        val ep = e.endpoint()
                        if (ep == null) {
                            pings[e.id] = -2
                        } else {
                            gate.withPermit { pings[e.id] = tcpPing(ep.first, ep.second) ?: -1 }
                        }
                        Unit
                    }
                }.awaitAll()
            }
            testing = false
            sortByPing = true
        }
    }

    val visible = remember(servers, query, sortByPing, pings.toMap()) {
        val filtered = if (query.isBlank()) servers
        else servers.filter { it.name.contains(query.trim(), ignoreCase = true) }
        if (sortByPing && pings.isNotEmpty())
            filtered.sortedBy { e -> pings[e.id]?.takeIf { it > 0 } ?: Int.MAX_VALUE }
        else filtered
    }
    val showFab by remember { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "hero") {
                Column(Modifier.fillMaxWidth()) {
                    HeroConnect(status, elapsed, onToggleConnect)
                    if (error != null) {
                        Spacer(Modifier.height(8.dp))
                        ErrorCard(error, onDismissError)
                    }
                }
            }
            item(key = "stats") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(Icons.Default.ArrowDownward, "Download", formatSpeed(rxSpeed), formatTotal(rxTotal), GreenOk, Modifier.weight(1f))
                    StatCard(Icons.Default.ArrowUpward, "Upload", formatSpeed(txSpeed), formatTotal(txTotal), Accent, Modifier.weight(1f))
                }
            }
            item(key = "selected") {
                SelectedServerCard(selected) { scope.launch { listState.animateScrollToItem(3) } }
            }
            item(key = "list_header") {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Servers", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${visible.size}", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(SurfaceHigh)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { testAll() }, enabled = !testing && status == VpnStatus.Disconnected) {
                            if (testing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Speed, "Test latency", tint = TextMain)
                        }
                        if (hasSubscriptions) {
                            IconButton(onClick = onUpdateSubscriptions, enabled = !isUpdating) {
                                if (isUpdating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Default.Refresh, "Update subscriptions", tint = TextMain)
                            }
                        }
                        IconButton(onClick = onAdd) { Icon(Icons.Default.Add, "Add server", tint = TextMain) }
                    }
                    SearchPill(query, { query = it }, Modifier.fillMaxWidth())
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionChip(Icons.Default.AutoAwesome, "Auto") { onAuto(pings.toMap()) }
                        ActionChip(Icons.Default.Shuffle, "Random", onClick = onRandom)
                        if (pings.isNotEmpty()) {
                            ActionChip(Icons.Default.Speed, "Fastest first", active = sortByPing) { sortByPing = !sortByPing }
                        }
                    }
                }
            }
            if (visible.isEmpty()) {
                item(key = "empty_servers") {
                    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CloudOff, null, tint = TextMuted, modifier = Modifier.size(64.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (servers.isEmpty()) "No servers yet" else "No results",
                            color = TextMuted, fontWeight = FontWeight.Bold, fontSize = 20.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (servers.isEmpty()) "Tap + to paste a link, add a subscription or create a server."
                            else "Try a different search.",
                            color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(visible, key = { it.id }) { entry ->
                    ServerCard(
                        entry = entry,
                        selected = entry.id == selectedId,
                        connected = status == VpnStatus.Connected && entry.id == selectedId,
                        ping = pings[entry.id],
                        onSelect = { onSelect(entry) },
                        onEdit = { onEdit(entry) },
                        onCopy = { onCopy(entry) },
                        onDuplicate = { onDuplicate(entry) },
                        onDelete = { onDelete(entry) }
                    )
                }
            }
        }
        if (showFab) {
            ConnectFab(status, onToggleConnect, Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 20.dp))
        }
    }
}

// ───────────────────────── add sheet & dialogs ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddSheet(
    onDismiss: () -> Unit,
    onPaste: () -> Unit,
    onEnterText: () -> Unit,
    onSubscription: () -> Unit,
    onCreate: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SurfaceC
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("Add server", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(10.dp))
            SheetRow(Icons.Default.ContentPaste, "Paste from clipboard", "Link, several links or Xray JSON", onPaste)
            SheetRow(Icons.Default.Link, "Enter link / JSON", "Type or paste a config", onEnterText)
            SheetRow(Icons.Default.CloudDownload, "Subscription URL", "Import a list of servers", onSubscription)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TextMuted.copy(alpha = 0.2f))
            Text("Create manually", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Column(Modifier.fillMaxWidth()) {
                Protocols.all.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { p ->
                            Text(
                                Protocols.label(p), color = TextMain, fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp, textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(SurfaceHigh)
                                    .clickable { onCreate(p) }.padding(vertical = 14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextMuted, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun TextInputDialog(
    title: String,
    label: String,
    singleLine: Boolean,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                label = { Text(label) }, singleLine = singleLine,
                minLines = if (singleLine) 1 else 4,
                shape = RoundedCornerShape(14.dp), colors = fieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ───────────────────────── settings ─────────────────────────

@Composable
internal fun SettingsScreen(
    themeMode: String,
    onTheme: (String) -> Unit,
    dns: String,
    onDns: (String) -> Unit,
    version: String,
    modifier: Modifier = Modifier
) {
    var dnsText by remember { mutableStateOf(dns) }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val shape = RoundedCornerShape(26.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape)
                    .background(Brush.linearGradient(listOf(Accent.copy(alpha = 0.30f), SurfaceC)))
                    .border(1.dp, Accent.copy(alpha = 0.30f), shape).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(Accent.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Shield, null, tint = Accent, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("ON Tunnel VPN", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Version $version", color = TextMuted, fontSize = 12.sp)
                }
            }
        }
        item {
            SettingsCard("Appearance", Icons.Default.SettingsBrightness) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        Triple("system", "System", Icons.Default.SettingsBrightness),
                        Triple("light", "Light", Icons.Default.LightMode),
                        Triple("dark", "Dark", Icons.Default.DarkMode)
                    ).forEach { (value, label, icon) ->
                        val on = themeMode == value
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            Modifier.weight(1f).clip(shape)
                                .background(if (on) Accent.copy(alpha = 0.16f) else SurfaceHigh.copy(alpha = 0.5f))
                                .border(1.5.dp, if (on) Accent else Color.Transparent, shape)
                                .clickable { onTheme(value) }.padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(icon, null, tint = if (on) Accent else TextMuted, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(label, color = if (on) Accent else TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        item {
            SettingsCard("DNS", Icons.Default.Tune) {
                OutlinedTextField(
                    value = dnsText,
                    onValueChange = { dnsText = it; onDns(it) },
                    label = { Text("DNS servers (comma separated)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp), colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Applied the next time you connect.", color = TextMuted, fontSize = 12.sp)
            }
        }
        item {
            SettingsCard("Supported protocols", Icons.Default.Info) {
                Text(
                    "VLESS (incl. Reality / XTLS Vision), VMess, Trojan, Shadowsocks (incl. 2022), SOCKS, HTTP, WireGuard and Hysteria2. " +
                        "Transports: TCP, WebSocket, gRPC, HTTPUpgrade, XHTTP and HTTP/2.",
                    color = TextMuted, fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(SurfaceC)
            .border(1.dp, TextMuted.copy(alpha = 0.12f), shape).padding(16.dp)
    ) {
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
