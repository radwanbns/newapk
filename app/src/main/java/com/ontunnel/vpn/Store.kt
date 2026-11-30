package com.ontunnel.vpn

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

enum class VpnStatus { Disconnected, Connecting, Connected, Disconnecting }

/** Process-wide connection state shared by the service and the UI. */
object TunnelState {
    val status = MutableStateFlow(VpnStatus.Disconnected)
    val error = MutableStateFlow<String?>(null)
}

/** One saved server: either a structured [profile] or a raw Xray JSON config. */
data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val profile: Profile,
    val rawJson: String = "",
    val group: String = ""
) {
    val protocol: String get() = if (rawJson.isNotBlank()) "json" else profile["protocol"].orEmpty()
    val name: String
        get() = profile["name"].orEmpty().ifBlank { profile["address"].orEmpty() }.ifBlank { "Server" }

    /** Short badge such as "VLESS · WS · TLS". */
    val badge: String
        get() {
            val parts = mutableListOf(Protocols.label(protocol))
            if (rawJson.isBlank()) {
                val net = profile["network"].orEmpty()
                if (net.isNotBlank() && net != "tcp") parts += net.uppercase()
                val sec = profile["security"].orEmpty()
                if (sec == "tls" || sec == "reality") parts += sec.uppercase()
            }
            return parts.joinToString(" · ")
        }

    /** host:port for display and latency tests; null when unknown or UDP-only. */
    fun endpoint(): Pair<String, Int>? {
        if (rawJson.isNotBlank()) return try {
            val ob = JSONObject(rawJson).getJSONArray("outbounds").getJSONObject(0)
            val st = ob.optJSONObject("settings")
            val node = st?.optJSONArray("vnext")?.optJSONObject(0)
                ?: st?.optJSONArray("servers")?.optJSONObject(0)
            val addr = node?.optString("address").orEmpty()
            val port = node?.optInt("port") ?: 0
            if (addr.isBlank() || port <= 0) null else addr to port
        } catch (_: Exception) { null }
        if (!Protocols.tcpTestable(protocol)) return null
        val port = profile["port"]?.toIntOrNull() ?: return null
        val addr = profile["address"].orEmpty()
        return if (addr.isBlank()) null else addr to port
    }

    fun toConfig(dns: String): String =
        if (rawJson.isNotBlank()) rawJson else ProfileCodec.buildConfig(profile, dns)

    fun toLink(): String = if (rawJson.isNotBlank()) rawJson else ProfileCodec.toLink(profile)
}

object Store {
    private const val PREFS = "on_tunnel_vpn"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context): List<Entry> {
        val raw = prefs(c).getString("servers", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val out = mutableListOf<Entry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val po = o.optJSONObject("p") ?: continue
            val map = mutableMapOf<String, String>()
            po.keys().forEach { k -> map[k] = po.optString(k) }
            out += Entry(o.optString("id"), map, o.optString("raw"), o.optString("group"))
        }
        return out
    }

    fun save(c: Context, list: List<Entry>) {
        val arr = JSONArray()
        list.forEach { e ->
            val p = JSONObject()
            e.profile.forEach { (k, v) -> p.put(k, v) }
            arr.put(JSONObject().put("id", e.id).put("raw", e.rawJson).put("group", e.group).put("p", p))
        }
        prefs(c).edit().putString("servers", arr.toString()).apply()
    }

    fun selectedId(c: Context): String = prefs(c).getString("selected", "") ?: ""
    fun setSelectedId(c: Context, id: String) = prefs(c).edit().putString("selected", id).apply()
    fun theme(c: Context): String = prefs(c).getString("theme", "system") ?: "system"
    fun setTheme(c: Context, v: String) = prefs(c).edit().putString("theme", v).apply()
    fun dns(c: Context): String = prefs(c).getString("dns", "1.1.1.1,8.8.8.8") ?: "1.1.1.1,8.8.8.8"
    fun setDns(c: Context, v: String) = prefs(c).edit().putString("dns", v).apply()
}

/** Turns pasted text / subscription bodies into entries. */
object Importer {

    /** Raw Xray JSON → entry (a tun inbound is added if the config has none). */
    fun fromJson(text: String, group: String = ""): Entry {
        val json = JSONObject(text)
        require(json.has("outbounds")) { "JSON does not contain outbounds" }
        val inbounds = json.optJSONArray("inbounds") ?: JSONArray().also { json.put("inbounds", it) }
        val hasTun = (0 until inbounds.length()).any { inbounds.optJSONObject(it)?.optString("protocol") == "tun" }
        if (!hasTun) inbounds.put(ProfileCodec.tunInbound())
        val name = json.optString("remarks").ifBlank { "Custom JSON" }
        return Entry(profile = mapOf("protocol" to "json", "name" to name), rawJson = json.toString(), group = group)
    }

    fun fromLink(link: String, group: String = ""): Entry {
        val p = ProfileCodec.parseLink(link)
        // Validate now so broken links are rejected at import time.
        ProfileCodec.buildConfig(p)
        return Entry(profile = p, group = group)
    }

    /** Parses one or many lines of links, or a single JSON. Returns entries + number of failures. */
    fun parseText(text: String, group: String = ""): Pair<List<Entry>, Int> {
        val t = text.trim()
        if (t.startsWith("{")) return listOf(fromJson(t, group)) to 0
        val entries = mutableListOf<Entry>()
        var failed = 0
        t.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
            try { entries += fromLink(line, group) } catch (_: Exception) { failed++ }
        }
        return entries to failed
    }

    suspend fun fetchSubscription(url: String): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "ONTunnelVPN/1.0")
        try {
            require(c.responseCode in 200..299) { "Server returned HTTP ${c.responseCode}" }
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Subscription bodies are usually Base64 of newline-separated links. */
    fun decodeSubscription(body: String): String {
        val t = body.trim()
        if ("://" in t) return t
        return try { ProfileCodec.b64Decode(t) } catch (_: Exception) { t }
    }
}
