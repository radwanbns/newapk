package com.ontunnel.vpn

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

/** A server is a flat map of string fields. The "protocol" key decides which fields apply. */
typealias Profile = Map<String, String>

data class FieldSpec(
    val key: String,
    val label: String,
    val options: List<String>? = null,
    val numeric: Boolean = false,
    val secret: Boolean = false
)

object Protocols {
    val all = listOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard", "hysteria2")
    val networks = listOf("tcp", "ws", "grpc", "httpupgrade", "xhttp", "h2")
    val securities = listOf("none", "tls", "reality")
    val vmessCiphers = listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero")
    val flows = listOf("none", "xtls-rprx-vision", "xtls-rprx-vision-udp443")
    val fingerprints = listOf("none", "chrome", "firefox", "safari", "ios", "android", "edge", "random", "randomized")
    val xhttpModes = listOf("auto", "packet-up", "stream-up", "stream-one")
    val grpcModes = listOf("gun", "multi")
    val ssMethods = listOf(
        "aes-128-gcm", "aes-256-gcm", "chacha20-ietf-poly1305", "xchacha20-ietf-poly1305",
        "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305", "none"
    )
    private val bool = listOf("false", "true")

    fun label(p: String) = when (p) {
        "vless" -> "VLESS"
        "vmess" -> "VMess"
        "trojan" -> "Trojan"
        "shadowsocks" -> "Shadowsocks"
        "socks" -> "SOCKS"
        "http" -> "HTTP"
        "wireguard" -> "WireGuard"
        "hysteria2" -> "Hysteria2"
        "json" -> "JSON"
        else -> p.uppercase()
    }

    /** Protocols whose server port speaks TCP, so a TCP connect time is a meaningful latency. */
    fun tcpTestable(p: String) = p in listOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http")

    fun defaults(protocol: String): Profile {
        val base = mutableMapOf("protocol" to protocol, "name" to "", "address" to "", "port" to "443")
        when (protocol) {
            "vless" -> base += mapOf("id" to "", "flow" to "none", "encryption" to "none",
                "network" to "tcp", "security" to "tls")
            "vmess" -> base += mapOf("id" to "", "alterId" to "0", "method" to "auto",
                "network" to "tcp", "security" to "tls")
            "trojan" -> base += mapOf("id" to "", "network" to "tcp", "security" to "tls")
            "shadowsocks" -> base += mapOf("id" to "", "method" to "aes-256-gcm", "port" to "8388")
            "socks" -> base += mapOf("user" to "", "id" to "", "port" to "1080")
            "http" -> base += mapOf("user" to "", "id" to "", "port" to "8080")
            "wireguard" -> base += mapOf("secretKey" to "", "peerPublicKey" to "", "preSharedKey" to "",
                "localAddress" to "10.0.0.2/32", "mtu" to "1280", "reserved" to "", "port" to "51820")
            "hysteria2" -> base += mapOf("id" to "", "sni" to "", "alpn" to "h3", "allowInsecure" to "false")
        }
        return base
    }

    private fun transport(p: Profile): List<FieldSpec> {
        val out = mutableListOf(FieldSpec("network", "Network", networks))
        when (p["network"]) {
            "tcp" -> {
                out += FieldSpec("headerType", "Header type", listOf("none", "http"))
                if (p["headerType"] == "http") {
                    out += FieldSpec("host", "Host"); out += FieldSpec("path", "Path")
                }
            }
            "ws", "httpupgrade", "h2" -> { out += FieldSpec("host", "Host"); out += FieldSpec("path", "Path") }
            "xhttp" -> {
                out += FieldSpec("host", "Host"); out += FieldSpec("path", "Path")
                out += FieldSpec("mode", "Mode", xhttpModes)
            }
            "grpc" -> {
                out += FieldSpec("path", "Service name"); out += FieldSpec("mode", "Mode", grpcModes)
            }
        }
        return out
    }

    private fun security(p: Profile): List<FieldSpec> {
        val out = mutableListOf(FieldSpec("security", "Security", securities))
        when (p["security"]) {
            "tls" -> {
                out += FieldSpec("sni", "SNI"); out += FieldSpec("fingerprint", "Fingerprint", fingerprints)
                out += FieldSpec("alpn", "ALPN (comma separated)")
                out += FieldSpec("allowInsecure", "Allow insecure", bool)
            }
            "reality" -> {
                out += FieldSpec("sni", "SNI (server name)"); out += FieldSpec("fingerprint", "Fingerprint", fingerprints)
                out += FieldSpec("publicKey", "Public key"); out += FieldSpec("shortId", "Short ID")
                out += FieldSpec("spiderX", "SpiderX")
            }
        }
        return out
    }

    /** Editor fields for the current values (fields appear/disappear with network & security). */
    fun fields(p: Profile): List<FieldSpec> {
        val out = mutableListOf(
            FieldSpec("name", "Remarks"),
            FieldSpec("address", "Server address"),
            FieldSpec("port", "Port", numeric = true)
        )
        when (p["protocol"]) {
            "vless" -> {
                out += FieldSpec("id", "UUID")
                out += FieldSpec("flow", "Flow", flows)
                out += FieldSpec("encryption", "Encryption")
                out += transport(p); out += security(p)
            }
            "vmess" -> {
                out += FieldSpec("id", "UUID")
                out += FieldSpec("alterId", "Alter ID", numeric = true)
                out += FieldSpec("method", "Cipher", vmessCiphers)
                out += transport(p); out += security(p)
            }
            "trojan" -> {
                out += FieldSpec("id", "Password", secret = true)
                out += transport(p); out += security(p)
            }
            "shadowsocks" -> {
                out += FieldSpec("method", "Method", ssMethods)
                out += FieldSpec("id", "Password", secret = true)
            }
            "socks", "http" -> {
                out += FieldSpec("user", "Username (optional)")
                out += FieldSpec("id", "Password (optional)", secret = true)
            }
            "wireguard" -> {
                out += FieldSpec("secretKey", "Private key", secret = true)
                out += FieldSpec("localAddress", "Local address (comma separated)")
                out += FieldSpec("peerPublicKey", "Peer public key")
                out += FieldSpec("preSharedKey", "Pre-shared key (optional)", secret = true)
                out += FieldSpec("mtu", "MTU", numeric = true)
                out += FieldSpec("reserved", "Reserved (e.g. 1,2,3)")
            }
            "hysteria2" -> {
                out += FieldSpec("id", "Auth password", secret = true)
                out += FieldSpec("sni", "SNI")
                out += FieldSpec("alpn", "ALPN")
                out += FieldSpec("allowInsecure", "Allow insecure", bool)
            }
        }
        return out
    }
}

object ProfileCodec {

    // ───────────────────────── link → profile ─────────────────────────

    fun parseLink(raw: String): Profile {
        val s = raw.trim()
        val scheme = s.substringBefore("://", "").lowercase()
        return when (scheme) {
            "vmess" -> parseVmess(s)
            "vless" -> parseStandard(s, "vless")
            "trojan" -> parseStandard(s, "trojan")
            "ss" -> parseShadowsocks(s)
            "socks", "socks5", "socks4" -> parseSocksHttp(s, "socks")
            "http", "https" -> parseSocksHttp(s, "http")
            "hysteria2", "hy2" -> parseHysteria2(s)
            "wireguard", "wg" -> parseWireGuard(s)
            else -> error("Unsupported link. Supported: vmess, vless, trojan, ss, socks, http, wireguard, hysteria2")
        }
    }

    private fun normalizeNetwork(n: String): String = when (n.lowercase().ifBlank { "tcp" }) {
        "raw" -> "tcp"
        "http", "h2" -> "h2"
        "splithttp" -> "xhttp"
        else -> n.lowercase()
    }

    private fun splitHostPort(hostPort: String, defaultPort: Int): Pair<String, Int> {
        val hp = hostPort.trim().trimEnd('/')
        if (hp.startsWith("[")) {
            val end = hp.indexOf(']')
            require(end > 0) { "Invalid server address" }
            return hp.substring(1, end) to (hp.substring(end + 1).removePrefix(":").toIntOrNull() ?: defaultPort)
        }
        val idx = hp.lastIndexOf(':')
        val host = if (idx > 0) hp.substring(0, idx) else hp
        val portText = if (idx > 0) hp.substring(idx + 1) else ""
        // Hysteria links may list ports like "443,5000-6000": use the first number.
        val port = portText.split(',', '-').firstOrNull()?.toIntOrNull() ?: defaultPort
        require(host.isNotBlank()) { "Invalid server address" }
        return host to port
    }

    /** Returns (userinfo, hostPort, query, fragment). userinfo is "" when there is no '@'. */
    private fun splitUrl(raw: String): List<String> {
        var rest = raw.substringAfter("://")
        val fragment = if ('#' in rest) decode(rest.substringAfter('#')) else ""
        rest = rest.substringBefore('#')
        val query = if ('?' in rest) rest.substringAfter('?') else ""
        rest = rest.substringBefore('?')
        val at = rest.lastIndexOf('@')
        val user = if (at >= 0) rest.substring(0, at) else ""
        val hostPort = if (at >= 0) rest.substring(at + 1) else rest
        return listOf(user, hostPort, query, fragment)
    }

    private fun parseStandard(raw: String, proto: String): Profile {
        val (userRaw, hostPort, query, fragment) = splitUrl(raw)
        require(userRaw.isNotBlank()) { if (proto == "vless") "UUID missing" else "Trojan password missing" }
        val (host, port) = splitHostPort(hostPort, 443)
        val q = params(query)
        val net = normalizeNetwork(q["type"].orEmpty())
        val sec = q["security"].orEmpty().lowercase().ifBlank { if (proto == "trojan") "tls" else "none" }
        val mode = q["mode"].orEmpty()
        val m = Protocols.defaults(proto).toMutableMap()
        m["name"] = fragment
        m["address"] = host
        m["port"] = port.toString()
        m["id"] = decode(userRaw)
        m["network"] = net
        m["security"] = sec
        m["headerType"] = q["headerType"].orEmpty().ifBlank { "none" }
        m["host"] = q["host"].orEmpty()
        m["path"] = if (net == "grpc") (q["serviceName"] ?: q["path"].orEmpty()) else q["path"].orEmpty()
        m["mode"] = if (net == "grpc") (if (mode == "multi") "multi" else "gun") else mode.ifBlank { "auto" }
        m["sni"] = q["sni"] ?: q["serverName"].orEmpty()
        m["fingerprint"] = q["fp"].orEmpty()
        m["alpn"] = q["alpn"].orEmpty()
        m["allowInsecure"] = (q["allowInsecure"] == "1" || q["allowInsecure"] == "true" || q["insecure"] == "1").toString()
        m["publicKey"] = q["pbk"].orEmpty()
        m["shortId"] = q["sid"].orEmpty()
        m["spiderX"] = q["spx"].orEmpty()
        if (proto == "vless") {
            m["flow"] = q["flow"].orEmpty().ifBlank { "none" }
            m["encryption"] = q["encryption"].orEmpty().ifBlank { "none" }
        }
        return m
    }

    private fun parseVmess(raw: String): Profile {
        val body = raw.substringAfter("://").substringBefore('#').trim()
        val d = JSONObject(b64Decode(body))
        val net = normalizeNetwork(d.optString("net", "tcp"))
        val tls = d.optString("tls").equals("tls", true)
        val m = Protocols.defaults("vmess").toMutableMap()
        m["name"] = d.optString("ps")
        m["address"] = d.getString("add")
        m["port"] = d.optString("port", "443")
        m["id"] = d.getString("id")
        m["alterId"] = d.optString("aid", "0").ifBlank { "0" }
        m["method"] = d.optString("scy").ifBlank { "auto" }
        m["network"] = net
        m["headerType"] = if (d.optString("type") == "http") "http" else "none"
        m["host"] = d.optString("host")
        m["path"] = d.optString("path")
        m["mode"] = if (net == "grpc") (if (d.optString("type") == "multi") "multi" else "gun") else "auto"
        m["security"] = if (tls) "tls" else "none"
        m["sni"] = d.optString("sni")
        m["fingerprint"] = d.optString("fp")
        m["alpn"] = d.optString("alpn")
        return m
    }

    private fun parseShadowsocks(raw: String): Profile {
        val (userRaw, hostPort, query, fragment) = splitUrl(raw)
        require(!params(query).containsKey("plugin")) { "Shadowsocks plugins are not supported" }
        val method: String
        val password: String
        val host: String
        val port: Int
        if (userRaw.isNotEmpty()) {
            // SIP002: ss://BASE64(method:password)@host:port  or  ss://method:password@host:port
            val cred = if (':' in decode(userRaw) && !looksBase64(userRaw)) decode(userRaw) else b64Decode(decode(userRaw))
            method = cred.substringBefore(':'); password = cred.substringAfter(':')
            val hp = splitHostPort(hostPort, 8388); host = hp.first; port = hp.second
        } else {
            // Legacy: ss://BASE64(method:password@host:port)
            val all = b64Decode(hostPort)
            val at = all.lastIndexOf('@')
            require(at > 0) { "Invalid Shadowsocks link" }
            val cred = all.substring(0, at)
            method = cred.substringBefore(':'); password = cred.substringAfter(':')
            val hp = splitHostPort(all.substring(at + 1), 8388); host = hp.first; port = hp.second
        }
        require(method.isNotBlank() && password.isNotBlank()) { "Invalid Shadowsocks credentials" }
        val m = Protocols.defaults("shadowsocks").toMutableMap()
        m["name"] = fragment; m["address"] = host; m["port"] = port.toString()
        m["method"] = method; m["id"] = password
        return m
    }

    private fun parseSocksHttp(raw: String, proto: String): Profile {
        val (userRaw, hostPort, _, fragment) = splitUrl(raw)
        var user = ""
        var pass = ""
        if (userRaw.isNotEmpty()) {
            val cred = if (':' in userRaw) decode(userRaw) else try { b64Decode(decode(userRaw)) } catch (_: Exception) { decode(userRaw) }
            user = cred.substringBefore(':'); pass = if (':' in cred) cred.substringAfter(':') else ""
        }
        val (host, port) = splitHostPort(hostPort, if (proto == "socks") 1080 else 8080)
        val m = Protocols.defaults(proto).toMutableMap()
        m["name"] = fragment; m["address"] = host; m["port"] = port.toString()
        m["user"] = user; m["id"] = pass
        return m
    }

    private fun parseHysteria2(raw: String): Profile {
        val (userRaw, hostPort, query, fragment) = splitUrl(raw)
        val q = params(query)
        require(q["obfs"].isNullOrBlank()) { "Hysteria2 obfuscation (salamander) is not supported" }
        val (host, port) = splitHostPort(hostPort, 443)
        val m = Protocols.defaults("hysteria2").toMutableMap()
        m["name"] = fragment; m["address"] = host; m["port"] = port.toString()
        m["id"] = decode(userRaw)
        m["sni"] = q["sni"].orEmpty()
        m["alpn"] = q["alpn"].orEmpty().ifBlank { "h3" }
        m["allowInsecure"] = (q["insecure"] == "1" || q["insecure"] == "true" || q["allowInsecure"] == "1").toString()
        return m
    }

    private fun parseWireGuard(raw: String): Profile {
        val (userRaw, hostPort, query, fragment) = splitUrl(raw)
        require(userRaw.isNotBlank()) { "WireGuard private key missing" }
        val q = params(query)
        val (host, port) = splitHostPort(hostPort, 51820)
        val m = Protocols.defaults("wireguard").toMutableMap()
        m["name"] = fragment; m["address"] = host; m["port"] = port.toString()
        m["secretKey"] = decode(userRaw)
        m["peerPublicKey"] = q["publickey"] ?: q["publicKey"].orEmpty()
        m["preSharedKey"] = q["presharedkey"] ?: q["preSharedKey"].orEmpty()
        m["localAddress"] = (q["address"] ?: q["ip"]).orEmpty().ifBlank { "10.0.0.2/32" }
        m["mtu"] = q["mtu"].orEmpty().ifBlank { "1280" }
        m["reserved"] = q["reserved"].orEmpty()
        return m
    }

    // ───────────────────────── profile → xray JSON ─────────────────────────

    fun buildConfig(p: Profile, dns: String = "1.1.1.1,8.8.8.8"): String {
        val proto = p["protocol"].orEmpty()
        val address = p["address"].orEmpty().trim()
        val port = p["port"]?.trim()?.toIntOrNull() ?: 0
        require(address.isNotBlank()) { "Server address is required" }
        require(port in 1..65535) { "Port must be between 1 and 65535" }
        val id = p["id"].orEmpty().trim()
        val out = JSONObject().put("tag", "proxy")

        when (proto) {
            "vmess" -> {
                require(id.isNotBlank()) { "UUID is required" }
                val user = JSONObject().put("id", id).put("alterId", p["alterId"]?.toIntOrNull() ?: 0)
                    .put("security", p["method"].orEmpty().ifBlank { "auto" })
                out.put("protocol", "vmess").put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().put("address", address).put("port", port).put("users", JSONArray().put(user)))))
                out.put("streamSettings", stream(p, address))
            }
            "vless" -> {
                require(id.isNotBlank()) { "UUID is required" }
                val user = JSONObject().put("id", id).put("encryption", p["encryption"].orEmpty().ifBlank { "none" })
                val flow = p["flow"].orEmpty()
                if (flow.isNotBlank() && flow != "none") user.put("flow", flow)
                out.put("protocol", "vless").put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().put("address", address).put("port", port).put("users", JSONArray().put(user)))))
                out.put("streamSettings", stream(p, address))
            }
            "trojan" -> {
                require(id.isNotBlank()) { "Password is required" }
                out.put("protocol", "trojan").put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().put("address", address).put("port", port).put("password", id))))
                out.put("streamSettings", stream(p, address))
            }
            "shadowsocks" -> {
                require(id.isNotBlank()) { "Password is required" }
                out.put("protocol", "shadowsocks").put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().put("address", address).put("port", port)
                        .put("method", p["method"].orEmpty().ifBlank { "aes-256-gcm" }).put("password", id))))
            }
            "socks", "http" -> {
                val srv = JSONObject().put("address", address).put("port", port)
                val user = p["user"].orEmpty().trim()
                if (user.isNotBlank()) srv.put("users", JSONArray().put(JSONObject().put("user", user).put("pass", id)))
                out.put("protocol", proto).put("settings", JSONObject().put("servers", JSONArray().put(srv)))
            }
            "wireguard" -> {
                val secret = p["secretKey"].orEmpty().trim()
                val peerKey = p["peerPublicKey"].orEmpty().trim()
                require(secret.isNotBlank()) { "Private key is required" }
                require(peerKey.isNotBlank()) { "Peer public key is required" }
                val peer = JSONObject().put("publicKey", peerKey).put("endpoint", hostPortText(address, port))
                    .put("allowedIPs", JSONArray().put("0.0.0.0/0").put("::/0"))
                p["preSharedKey"].orEmpty().trim().takeIf { it.isNotBlank() }?.let { peer.put("preSharedKey", it) }
                val settings = JSONObject().put("secretKey", secret)
                    .put("address", csv(p["localAddress"].orEmpty().ifBlank { "10.0.0.2/32" }))
                    .put("peers", JSONArray().put(peer))
                    .put("mtu", p["mtu"]?.toIntOrNull() ?: 1280)
                val reserved = p["reserved"].orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }
                if (reserved.size == 3) settings.put("reserved", JSONArray(reserved))
                out.put("protocol", "wireguard").put("settings", settings)
            }
            "hysteria2" -> {
                require(id.isNotBlank()) { "Auth password is required" }
                val sni = p["sni"].orEmpty().trim().ifBlank { address }
                val tls = JSONObject().put("serverName", sni)
                    .put("alpn", csv(p["alpn"].orEmpty().ifBlank { "h3" }))
                if (p["allowInsecure"] == "true") tls.put("allowInsecure", true)
                out.put("protocol", "hysteria")
                    .put("settings", JSONObject().put("version", 2).put("address", address).put("port", port))
                    .put("streamSettings", JSONObject().put("network", "hysteria").put("security", "tls")
                        .put("tlsSettings", tls)
                        .put("hysteriaSettings", JSONObject().put("version", 2).put("auth", id)))
            }
            else -> error("Unsupported protocol")
        }
        return wrap(out, dns)
    }

    private fun stream(p: Profile, address: String): JSONObject {
        val net = p["network"].orEmpty().ifBlank { "tcp" }
        val sec = p["security"].orEmpty().ifBlank { "none" }
        val host = p["host"].orEmpty().trim()
        val path = p["path"].orEmpty().trim()
        val sni = p["sni"].orEmpty().trim().ifBlank { host.substringBefore(',') }.ifBlank { address }
        val hostHeader = host.ifBlank { sni }
        val s = JSONObject().put("network", net).put("security", sec)

        when (sec) {
            "tls" -> {
                val tls = JSONObject().put("serverName", sni)
                // Marker only: TlsInsecureCompat converts it to certificate pinning (new Xray removed allowInsecure).
                if (p["allowInsecure"] == "true") tls.put("allowInsecure", true)
                p["alpn"].orEmpty().takeIf { it.isNotBlank() }?.let { tls.put("alpn", csv(it)) }
                p["fingerprint"].orEmpty().takeIf { it.isNotBlank() && it != "none" }?.let { tls.put("fingerprint", it) }
                s.put("tlsSettings", tls)
            }
            "reality" -> {
                val pbk = p["publicKey"].orEmpty().trim()
                require(pbk.isNotBlank()) { "Reality public key is required" }
                s.put("realitySettings", JSONObject()
                    .put("serverName", sni)
                    .put("fingerprint", p["fingerprint"].orEmpty().takeIf { it.isNotBlank() && it != "none" } ?: "chrome")
                    .put("publicKey", pbk)
                    .put("shortId", p["shortId"].orEmpty().trim())
                    .put("spiderX", p["spiderX"].orEmpty().ifBlank { "/" }))
            }
        }
        when (net) {
            "tcp" -> if (p["headerType"] == "http") {
                val headers = JSONObject()
                if (host.isNotBlank()) headers.put("Host", csv(host))
                s.put("tcpSettings", JSONObject().put("header", JSONObject().put("type", "http")
                    .put("request", JSONObject().put("version", "1.1").put("method", "GET")
                        .put("path", csv(path.ifBlank { "/" })).put("headers", headers))))
            }
            "ws" -> s.put("wsSettings", JSONObject().put("path", path.ifBlank { "/" })
                .put("headers", JSONObject().put("Host", hostHeader)))
            "grpc" -> s.put("grpcSettings", JSONObject().put("serviceName", path)
                .put("multiMode", p["mode"] == "multi"))
            "httpupgrade" -> s.put("httpupgradeSettings", JSONObject().put("path", path.ifBlank { "/" }).put("host", hostHeader))
            "xhttp" -> s.put("xhttpSettings", JSONObject().put("path", path.ifBlank { "/" })
                .put("host", hostHeader).put("mode", p["mode"].orEmpty().ifBlank { "auto" }))
            "h2" -> s.put("httpSettings", JSONObject().put("path", path.ifBlank { "/" }).put("host", csv(hostHeader)))
        }
        return s
    }

    fun tunInbound(): JSONObject = JSONObject().put("tag", "tun").put("protocol", "tun")
        .put("settings", JSONObject().put("name", "ontun0").put("MTU", 1500).put("userLevel", 8))
        .put("sniffing", JSONObject().put("enabled", true).put("destOverride", JSONArray().put("http").put("tls").put("quic")))

    private fun wrap(proxy: JSONObject, dns: String): String =
        JSONObject().put("log", JSONObject().put("loglevel", "warning"))
            .put("inbounds", JSONArray().put(tunInbound()))
            .put("outbounds", JSONArray().put(proxy)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole")))
            .put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", JSONArray()))
            .put("dns", JSONObject().put("servers", csv(dns.ifBlank { "1.1.1.1,8.8.8.8" })))
            .toString()

    // ───────────────────────── profile → share link ─────────────────────────

    fun toLink(p: Profile): String {
        val name = enc(p["name"].orEmpty().ifBlank { p["address"].orEmpty() })
        val addr = p["address"].orEmpty()
        val hostPart = if (':' in addr) "[$addr]" else addr
        val port = p["port"].orEmpty()
        val id = p["id"].orEmpty()
        return when (p["protocol"]) {
            "vmess" -> {
                val j = JSONObject().put("v", "2").put("ps", p["name"].orEmpty().ifBlank { addr })
                    .put("add", addr).put("port", port).put("id", id)
                    .put("aid", p["alterId"].orEmpty().ifBlank { "0" }).put("scy", p["method"].orEmpty().ifBlank { "auto" })
                    .put("net", p["network"].orEmpty().ifBlank { "tcp" })
                    .put("type", if (p["network"] == "grpc") p["mode"].orEmpty() else p["headerType"].orEmpty().ifBlank { "none" })
                    .put("host", p["host"].orEmpty()).put("path", p["path"].orEmpty())
                    .put("tls", if (p["security"] == "tls") "tls" else "")
                    .put("sni", p["sni"].orEmpty()).put("alpn", p["alpn"].orEmpty())
                    .put("fp", p["fingerprint"].orEmpty().let { if (it == "none") "" else it })
                "vmess://" + Base64.encodeToString(j.toString().toByteArray(), Base64.NO_WRAP)
            }
            "vless", "trojan" -> {
                val q = linkedMapOf<String, String>()
                if (p["protocol"] == "vless") {
                    q["encryption"] = p["encryption"].orEmpty().ifBlank { "none" }
                    p["flow"].orEmpty().takeIf { it.isNotBlank() && it != "none" }?.let { q["flow"] = it }
                }
                val sec = p["security"].orEmpty().ifBlank { "none" }
                q["security"] = sec
                if (sec == "tls" || sec == "reality") {
                    p["sni"].orEmpty().takeIf { it.isNotBlank() }?.let { q["sni"] = it }
                    p["fingerprint"].orEmpty().takeIf { it.isNotBlank() && it != "none" }?.let { q["fp"] = it }
                }
                if (sec == "tls") {
                    p["alpn"].orEmpty().takeIf { it.isNotBlank() }?.let { q["alpn"] = it }
                    if (p["allowInsecure"] == "true") q["allowInsecure"] = "1"
                }
                if (sec == "reality") {
                    q["pbk"] = p["publicKey"].orEmpty()
                    p["shortId"].orEmpty().takeIf { it.isNotBlank() }?.let { q["sid"] = it }
                    p["spiderX"].orEmpty().takeIf { it.isNotBlank() }?.let { q["spx"] = it }
                }
                val net = p["network"].orEmpty().ifBlank { "tcp" }
                q["type"] = net
                fun put(k: String, v: String?) { if (!v.isNullOrBlank()) q[k] = v }
                when (net) {
                    "tcp" -> if (p["headerType"] == "http") {
                        q["headerType"] = "http"; put("host", p["host"]); put("path", p["path"])
                    }
                    "ws", "httpupgrade", "h2" -> { put("host", p["host"]); put("path", p["path"]) }
                    "xhttp" -> { put("host", p["host"]); put("path", p["path"]); put("mode", p["mode"]) }
                    "grpc" -> { put("serviceName", p["path"]); put("mode", p["mode"]) }
                }
                val query = q.entries.joinToString("&") { "${it.key}=${enc(it.value)}" }
                "${p["protocol"]}://${enc(id)}@$hostPart:$port?$query#$name"
            }
            "shadowsocks" -> {
                val cred = Base64.encodeToString(
                    "${p["method"].orEmpty()}:$id".toByteArray(),
                    Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
                )
                "ss://$cred@$hostPart:$port#$name"
            }
            "socks", "http" -> {
                val user = p["user"].orEmpty()
                val auth = if (user.isNotBlank()) "${enc(user)}:${enc(id)}@" else ""
                "${p["protocol"]}://$auth$hostPart:$port#$name"
            }
            "hysteria2" -> {
                val q = mutableListOf<String>()
                p["sni"].orEmpty().takeIf { it.isNotBlank() }?.let { q += "sni=${enc(it)}" }
                p["alpn"].orEmpty().takeIf { it.isNotBlank() }?.let { q += "alpn=${enc(it)}" }
                if (p["allowInsecure"] == "true") q += "insecure=1"
                "hysteria2://${enc(id)}@$hostPart:$port" + (if (q.isEmpty()) "" else "?" + q.joinToString("&")) + "#$name"
            }
            "wireguard" -> {
                val q = mutableListOf("publickey=${enc(p["peerPublicKey"].orEmpty())}",
                    "address=${enc(p["localAddress"].orEmpty())}", "mtu=${enc(p["mtu"].orEmpty())}")
                p["preSharedKey"].orEmpty().takeIf { it.isNotBlank() }?.let { q += "presharedkey=${enc(it)}" }
                p["reserved"].orEmpty().takeIf { it.isNotBlank() }?.let { q += "reserved=${enc(it)}" }
                "wireguard://${enc(p["secretKey"].orEmpty())}@$hostPart:$port?${q.joinToString("&")}#$name"
            }
            else -> ""
        }
    }

    // ───────────────────────── helpers ─────────────────────────

    private fun hostPortText(host: String, port: Int) = if (':' in host) "[$host]:$port" else "$host:$port"

    private fun looksBase64(s: String) = s.isNotEmpty() && s.all { it.isLetterOrDigit() || it in "+/=-_" }

    fun b64Decode(s: String): String {
        val clean = s.trim().replace("\n", "").replace("\r", "")
        for (flag in intArrayOf(Base64.DEFAULT, Base64.URL_SAFE)) {
            try { return String(Base64.decode(clean, flag), Charsets.UTF_8) } catch (_: Exception) {}
        }
        error("Invalid Base64 data in link")
    }

    private fun params(raw: String?): Map<String, String> = raw.orEmpty().split("&").mapNotNull {
        if (it.isBlank()) return@mapNotNull null
        val kv = it.split("=", limit = 2)
        decode(kv[0]) to decode(kv.getOrElse(1) { "" })
    }.toMap()

    private fun decode(s: String?): String = try {
        URLDecoder.decode(s.orEmpty().replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        s.orEmpty()
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun csv(s: String?): JSONArray = JSONArray().also { a ->
        s.orEmpty().split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach(a::put)
    }
}
