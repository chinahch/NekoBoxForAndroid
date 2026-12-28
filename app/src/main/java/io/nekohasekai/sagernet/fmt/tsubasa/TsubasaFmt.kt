package io.nekohasekai.sagernet.fmt.tsubasa

import android.util.Base64
import io.nekohasekai.sagernet.ktx.wrapIPV6Host
import moe.matsuri.nb4a.proxy.config.ConfigBean
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

const val CONFIG_TYPE_TSUBASA = 2

data class TsubasaSpec(
    var name: String = "",
    var serverAddress: String = "",
    var serverPort: Int = 15300,
    var portEnd: Int = 0,
    var password: String = "",
    var obfs: Boolean = false,
    var look: String = "",
    var sni: String = "",
    var paths: Int = 4,
    var hop: String = "",
    var maxRate: String = "",
    var window: String = "",
    var fecTarget: String = "",
    var streamsTcp: Boolean = true,
    var ip: String = "",
) {
    fun toJson(): String {
        return JSONObject().apply {
            put("name", name)
            put("serverAddress", serverAddress)
            put("serverPort", serverPort)
            if (portEnd > serverPort) put("portEnd", portEnd)
            put("password", password)
            put("obfs", obfs)
            if (look.isNotBlank()) put("look", look)
            if (sni.isNotBlank()) put("sni", sni)
            put("paths", paths.coerceIn(1, 16))
            if (hop.isNotBlank()) put("hop", hop)
            if (maxRate.isNotBlank()) put("maxRate", maxRate)
            if (window.isNotBlank()) put("window", window)
            if (fecTarget.isNotBlank()) put("fecTarget", fecTarget)
            put("streamsTcp", streamsTcp)
            if (ip.isNotBlank()) put("ip", ip)
        }.toString()
    }

    fun toConfigBean(): ConfigBean {
        return ConfigBean().apply {
            initializeDefaultValues()
            type = CONFIG_TYPE_TSUBASA
            name = this@TsubasaSpec.name
            serverAddress = this@TsubasaSpec.serverAddress
            serverPort = this@TsubasaSpec.serverPort
            config = this@TsubasaSpec.toJson()
        }
    }

    fun toUri(): String {
        val userInfo = password.split(":", limit = 2).joinToString(":") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        val hostPart = serverAddress.wrapIPV6Host()
        val params = LinkedHashMap<String, String>()
        if (look.equals("quic", ignoreCase = true)) {
            params["look"] = "quic"
            if (sni.isNotBlank()) params["sni"] = sni
        } else if (obfs) {
            params["obfs"] = "tls"
        }
        if (paths in 1..16 && paths != 4) params["paths"] = paths.toString()
        if (hop.isNotBlank()) params["hop"] = hop
        if (maxRate.isNotBlank()) params["max-rate"] = maxRate
        if (window.isNotBlank()) params["window"] = window
        if (fecTarget.isNotBlank()) params["fec-target"] = fecTarget
        if (!streamsTcp) params["streams"] = "0"
        if (ip.isNotBlank()) params["ip"] = ip
        val qs = params.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, "UTF-8").replace("+", "%20")}"
        }
        val frag = if (name.isNotBlank()) {
            "#" + URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        } else {
            ""
        }
        return "tsubasa://$userInfo@$hostPart:$serverPort${if (qs.isNotEmpty()) "?$qs" else ""}$frag"
    }

    private fun tomlEscape(value: String): String {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
    }

    fun buildYamabikoConfig(socksPort: Int, resolvedHost: String? = null): String {
        val sb = StringBuilder()
        val effectiveHost = resolvedHost?.trim()?.takeIf { it.isNotEmpty() } ?: serverAddress
        val hostPart = effectiveHost.wrapIPV6Host()
        val tunAddr = ip.trim().ifEmpty { "10.9.0.2/24" }
        sb.appendLine("password = \"${tomlEscape(password)}\"")
        sb.appendLine("server = \"${tomlEscape("$hostPart:$serverPort")}\"")
        sb.appendLine("tun-addr = \"${tomlEscape(tunAddr)}\"")
        sb.appendLine("socks-listen = \"127.0.0.1:$socksPort\"")
        sb.appendLine("transport = \"udp\"")
        sb.appendLine("paths = ${paths.coerceIn(1, 16)}")
        if (hop.isNotBlank()) sb.appendLine("hop = \"${tomlEscape(hop)}\"")
        if (maxRate.isNotBlank()) sb.appendLine("max-rate = \"${tomlEscape(maxRate)}\"")
        if (window.isNotBlank()) sb.appendLine("window = \"${tomlEscape(window)}\"")
        if (look.equals("quic", ignoreCase = true)) {
            sb.appendLine("look = \"quic\"")
            if (sni.isNotBlank()) sb.appendLine("look-name = \"${tomlEscape(sni)}\"")
        } else if (obfs) {
            sb.appendLine()
            sb.appendLine("[obfs]")
            sb.appendLine("enabled = true")
        }
        sb.appendLine()
        sb.appendLine("[fec]")
        sb.appendLine("enabled = true")
        val targetVal = fecTarget.trim().toDoubleOrNull()
        if (targetVal != null && targetVal > 0.0) {
            sb.appendLine("target = $targetVal")
        }
        sb.appendLine()
        sb.appendLine("[streams]")
        sb.appendLine("tcp = ${if (streamsTcp) "true" else "false"}")
        return sb.toString()
    }

    companion object {
        fun fromJson(raw: String, fallbackName: String = "", fallbackHost: String = "", fallbackPort: Int = 15300): TsubasaSpec {
            val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            return TsubasaSpec(
                name = obj.optString("name", fallbackName).ifBlank { fallbackName },
                serverAddress = obj.optString("serverAddress", fallbackHost).ifBlank { fallbackHost },
                serverPort = obj.optInt("serverPort", fallbackPort).takeIf { it in 1..65535 } ?: fallbackPort,
                portEnd = obj.optInt("portEnd", 0),
                password = obj.optString("password", ""),
                obfs = obj.optBoolean("obfs", false),
                look = obj.optString("look", ""),
                sni = obj.optString("sni", ""),
                paths = obj.optInt("paths", 4).coerceIn(1, 16),
                hop = obj.optString("hop", ""),
                maxRate = obj.optString("maxRate", ""),
                window = obj.optString("window", ""),
                fecTarget = obj.optString("fecTarget", ""),
                streamsTcp = obj.optBoolean("streamsTcp", true),
                ip = obj.optString("ip", ""),
            )
        }
    }
}

fun ConfigBean.isTsubasa(): Boolean = type == CONFIG_TYPE_TSUBASA

fun ConfigBean.toTsubasaSpec(): TsubasaSpec = TsubasaSpec.fromJson(config, name, serverAddress, serverPort)

fun ConfigBean.buildYamabikoConfig(socksPort: Int, resolvedHost: String? = null): String =
    toTsubasaSpec().buildYamabikoConfig(socksPort, resolvedHost)

fun ConfigBean.toTsubasaUri(): String = toTsubasaSpec().toUri()

private fun urlDecode(s: String): String = try {
    URLDecoder.decode(s, "UTF-8")
} catch (_: Exception) {
    s
}

private fun parseEndpointHostPort(raw: String): Pair<String, Pair<Int, Int>> {
    val host: String
    val portPart: String
    if (raw.startsWith("[")) {
        val end = raw.indexOf(']')
        require(end > 0 && end + 1 < raw.length && raw[end + 1] == ':') { "Invalid IPv6 host:port in $raw" }
        host = raw.substring(1, end)
        portPart = raw.substring(end + 2)
    } else {
        val idx = raw.lastIndexOf(':')
        require(idx > 0) { "Missing port in $raw" }
        host = raw.substring(0, idx)
        portPart = raw.substring(idx + 1)
    }
    val rangeParts = portPart.split('-', limit = 2)
    val startPort = rangeParts[0].toInt()
    require(startPort in 1..65535) { "Invalid port: $startPort" }
    val endPort = if (rangeParts.size == 2) rangeParts[1].toIntOrNull() ?: 0 else 0
    return host to (startPort to endPort)
}

fun parseTsubasa(link: String): ConfigBean {
    val trimmed = link.trim()
    val importPrefix = "tsubasa://import/v1/"
    if (trimmed.startsWith(importPrefix)) {
        var payload = trimmed.removePrefix(importPrefix).filter { !it.isWhitespace() }
        payload = payload.substringBefore('#').substringBefore('?')
        while (payload.length % 4 != 0) payload += "="
        val decoded = try {
            Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP)
        } catch (_: Exception) {
            Base64.decode(payload, Base64.DEFAULT)
        }
        val json = JSONObject(String(decoded, Charsets.UTF_8))
        val servers = json.optJSONArray("servers")
        val first = if (servers != null && servers.length() > 0) servers.optString(0) else ""
        val (host, ports) = parseEndpointHostPort(first)
        val range = json.optString("portRange", "")
        val rangeEnd = range.substringAfter('-', "").toIntOrNull() ?: ports.second
        val hopSeconds = json.optInt("portHopSeconds", 0)
        val hopStr = if (hopSeconds > 0) "${hopSeconds}s" else ""
        val look = json.optString("look", "").trim().lowercase()
        val spec = TsubasaSpec(
            name = json.optString("name", ""),
            serverAddress = host,
            serverPort = ports.first,
            portEnd = rangeEnd,
            password = json.optString("password", ""),
            obfs = json.optBoolean("obfs", false),
            look = if (look == "quic") "quic" else "",
            sni = json.optString("lookName", ""),
            paths = json.optInt("paths", 4).coerceIn(1, 16),
            hop = hopStr,
            fecTarget = if (json.has("fecTarget")) json.opt("fecTarget")?.toString().orEmpty() else "",
            streamsTcp = true,
            ip = json.optString("tunAddr", ""),
        )
        return spec.toConfigBean()
    }

    require(trimmed.startsWith("tsubasa://")) { "Not a tsubasa:// link" }
    val withoutScheme = trimmed.removePrefix("tsubasa://")
    val hashIdx = withoutScheme.indexOf('#')
    val name = if (hashIdx >= 0) urlDecode(withoutScheme.substring(hashIdx + 1)) else ""
    val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
    val qIdx = beforeHash.indexOf('?')
    val queryRaw = if (qIdx >= 0) beforeHash.substring(qIdx + 1) else ""
    val authority = if (qIdx >= 0) beforeHash.substring(0, qIdx) else beforeHash
    val atIdx = authority.lastIndexOf('@')
    require(atIdx > 0) { "Missing credentials in tsubasa:// link" }
    val password = urlDecode(authority.substring(0, atIdx))
    val hostPort = authority.substring(atIdx + 1)
    val (host, ports) = parseEndpointHostPort(hostPort)

    val q = HashMap<String, String>()
    if (queryRaw.isNotEmpty()) {
        for (pair in queryRaw.split('&')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val k = if (eq >= 0) pair.substring(0, eq).lowercase() else pair.lowercase()
            val v = if (eq >= 0) urlDecode(pair.substring(eq + 1)) else ""
            q[k] = v
        }
    }
    val tr = q["transport"].orEmpty().lowercase()
    require(tr != "faketcp" && tr != "faketcp-auto") { "faketcp is not supported on unrooted Android" }

    val look = q["look"].orEmpty().lowercase()
    val obfsVal = q["obfs"].orEmpty().lowercase()
    val streamsVal = q["streams"].orEmpty().lowercase()
    val spec = TsubasaSpec(
        name = name,
        serverAddress = host,
        serverPort = ports.first,
        portEnd = ports.second,
        password = password,
        obfs = look.isEmpty() && (obfsVal == "tls" || obfsVal == "1" || obfsVal == "true"),
        look = if (look == "quic") "quic" else "",
        sni = q["sni"].orEmpty(),
        paths = (q["paths"]?.toIntOrNull() ?: 4).coerceIn(1, 16),
        hop = q["hop"].orEmpty(),
        maxRate = q["max-rate"].orEmpty(),
        window = q["window"].orEmpty(),
        fecTarget = q["fec-target"].orEmpty(),
        streamsTcp = streamsVal != "0" && streamsVal != "false",
        ip = q["ip"].orEmpty(),
    )
    return spec.toConfigBean()
}
