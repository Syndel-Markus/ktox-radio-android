package `in`.ktox.radio.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Parses Icecast 2.4 status-json.xsl.
 * Icecast emits icestats.source as a JSON array when several mounts exist, a single JSON object when
 * exactly one exists, and omits it entirely when there are none. All three shapes are handled.
 */
object IcecastParser {

    data class Result(val serverId: String?, val mounts: List<IcecastMount>)

    fun parse(json: String): Result {
        val root = JSONObject(json)
        val stats = root.optJSONObject("icestats") ?: return Result(null, emptyList())
        val serverId = stats.optStringOrNull("server_id")
        val mounts = when (val src = stats.opt("source")) {
            is JSONArray -> (0 until src.length()).mapNotNull { src.optJSONObject(it)?.let(::parseMount) }
            is JSONObject -> listOfNotNull(parseMount(src))
            else -> emptyList()
        }
        return Result(serverId, mounts)
    }

    internal fun parseMount(o: JSONObject): IcecastMount? {
        val listenUrl = o.optStringOrNull("listenurl") ?: return null
        val path = pathOf(listenUrl) ?: return null
        val audioInfo = parseAudioInfo(o.optStringOrNull("audio_info"))
        return IcecastMount(
            path = path,
            listenUrl = listenUrl,
            serverName = o.optTextOrNull("server_name"),
            description = o.optTextOrNull("server_description"),
            genre = o.optTextOrNull("genre"),
            title = o.optTextOrNull("title"),
            artist = o.optTextOrNull("artist"),
            serverType = o.optStringOrNull("server_type"),
            streamStart = o.optStringOrNull("stream_start_iso8601") ?: o.optStringOrNull("stream_start"),
            bitrateKbps = leadingInt(o.opt("bitrate")) ?: leadingInt(o.opt("ice-bitrate")) ?: audioInfo["bitrate"]
                ?: audioInfo["ice-bitrate"],
            sampleRateHz = leadingInt(o.opt("samplerate")) ?: audioInfo["samplerate"] ?: audioInfo["ice-samplerate"],
            channels = leadingInt(o.opt("channels")) ?: audioInfo["channels"] ?: audioInfo["ice-channels"],
            listeners = leadingInt(o.opt("listeners")) ?: 0,
        )
    }

    internal fun pathOf(listenUrl: String): String? = try {
        URI(listenUrl).rawPath?.takeIf { it.isNotEmpty() && it != "/" }
    } catch (e: Exception) {
        listenUrl.substringAfter("://", listenUrl).let { s ->
            val i = s.indexOf('/')
            if (i >= 0 && i < s.length - 1) s.substring(i) else null
        }
    }

    /** "bitrate=128Kbs;samplerate=44100;channels=2" -> map of leading ints. */
    internal fun parseAudioInfo(info: String?): Map<String, Int> {
        if (info.isNullOrBlank()) return emptyMap()
        return info.split(';', '&').mapNotNull { part ->
            val kv = part.split('=', limit = 2)
            if (kv.size != 2) return@mapNotNull null
            val v = leadingInt(kv[1]) ?: return@mapNotNull null
            kv[0].trim().lowercase() to v
        }.toMap()
    }

    /** Accepts 128, "128", "128Kbs", " 44100 " -> Int; anything else -> null. */
    internal fun leadingInt(v: Any?): Int? = when (v) {
        null, JSONObject.NULL -> null
        is Number -> v.toInt()
        else -> Regex("^\\s*(\\d+)").find(v.toString())?.groupValues?.get(1)?.toIntOrNull()
    }

    /** Display text: HTML entities decoded, mojibake repaired, control characters removed. */
    private fun JSONObject.optTextOrNull(key: String): String? = TextClean.clean(optStringOrNull(key))

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val v = opt(key) ?: return null
        val s = v.toString().trim()
        return s.ifEmpty { null }
    }
}
