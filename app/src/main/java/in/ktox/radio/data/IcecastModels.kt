package `in`.ktox.radio.data

/** One mountpoint as reported by Icecast's status-json.xsl. */
data class IcecastMount(
    val path: String,
    val listenUrl: String,
    val serverName: String? = null,
    val description: String? = null,
    val genre: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val serverType: String? = null,
    val streamStart: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val listeners: Int = 0,
) {
    /**
     * Icecast lists configured-but-idle mounts (like /KTOX-Live with no source) as a stub that only has
     * listenurl/listeners. A mount with a connected source always reports server_type and stream_start.
     */
    val isLive: Boolean get() = !serverType.isNullOrBlank() || !streamStart.isNullOrBlank()

    /** Best "now playing" text: ICY title (optionally with artist). */
    val nowPlaying: String?
        get() {
            val t = title?.takeIf { it.isNotBlank() } ?: return null
            val a = artist?.takeIf { it.isNotBlank() }
            return if (a != null && !t.contains(a)) "$a - $t" else t
        }
}

enum class KtoxLiveMode { LIVE, FALLBACK, OFFLINE, UNKNOWN }

/** A station card shown in the UI and handed to the player. */
data class StationInfo(
    val id: String,
    val name: String,
    val url: String,
    val online: Boolean,
    val statusLabel: String,
    val nowPlaying: String? = null,
    val description: String? = null,
    val genre: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val listeners: Int = 0,
)

data class StationDirectory(
    val ktoxLive: StationInfo,
    val ktoxLiveMode: KtoxLiveMode,
    val sdr: StationInfo,
    val others: List<StationInfo>,
    val serverId: String? = null,
    val fetchedAtMs: Long = 0L,
    val error: String? = null,
)
