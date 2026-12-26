package `in`.ktox.radio.data

import java.util.Locale

/** Turns raw mounts into the pinned official stations + "Other Live Streams". */
object DirectoryBuilder {

    fun build(result: IcecastParser.Result, nowMs: Long = System.currentTimeMillis()): StationDirectory {
        val byPath = result.mounts.associateBy { it.path.lowercase(Locale.ROOT) }
        val live = byPath[Stations.PATH_LIVE.lowercase(Locale.ROOT)]
        val fallback = byPath[Stations.PATH_FALLBACK.lowercase(Locale.ROOT)]
        val sdr = byPath[Stations.PATH_SDR.lowercase(Locale.ROOT)]

        val (ktoxLive, mode) = when {
            live?.isLive == true -> live.toStation(Stations.ID_KTOX_LIVE, Stations.NAME_KTOX_LIVE, Stations.URL_LIVE, Stations.LABEL_LIVE) to KtoxLiveMode.LIVE
            fallback?.isLive == true -> fallback.toStation(Stations.ID_KTOX_LIVE, Stations.NAME_KTOX_LIVE, Stations.URL_FALLBACK, Stations.LABEL_FALLBACK) to KtoxLiveMode.FALLBACK
            else -> StationInfo(Stations.ID_KTOX_LIVE, Stations.NAME_KTOX_LIVE, Stations.URL_FALLBACK, false, Stations.LABEL_OFFLINE) to KtoxLiveMode.OFFLINE
        }

        val sdrStation = if (sdr?.isLive == true) {
            sdr.toStation(Stations.ID_KTOX_SDR, Stations.NAME_KTOX_SDR, Stations.URL_SDR, "Live").let {
                it.copy(nowPlaying = sdr.nowPlaying ?: sdr.serverName ?: "Live")
            }
        } else {
            StationInfo(Stations.ID_KTOX_SDR, Stations.NAME_KTOX_SDR, Stations.URL_SDR, false, Stations.LABEL_OFFLINE, nowPlaying = Stations.LABEL_OFFLINE)
        }

        val others = result.mounts
            .filter { it.isLive && it.path.lowercase(Locale.ROOT) !in Stations.OFFICIAL_PATHS }
            .distinctBy { it.path.lowercase(Locale.ROOT) }
            .sortedBy { (it.serverName ?: it.path).lowercase(Locale.ROOT) }
            .map { m ->
                m.toStation(
                    id = Stations.ID_MOUNT_PREFIX + m.path,
                    name = m.serverName ?: m.path.removePrefix("/"),
                    url = Stations.mountUrl(m.path),
                    label = "Live",
                )
            }

        return StationDirectory(ktoxLive, mode, sdrStation, others, result.serverId, nowMs)
    }

    /** Used when status-json.xsl can't be fetched: still let the user try every official stream. */
    fun unknown(error: String?, nowMs: Long = System.currentTimeMillis()) = StationDirectory(
        ktoxLive = StationInfo(Stations.ID_KTOX_LIVE, Stations.NAME_KTOX_LIVE, Stations.URL_LIVE, true, Stations.LABEL_UNKNOWN),
        ktoxLiveMode = KtoxLiveMode.UNKNOWN,
        sdr = StationInfo(Stations.ID_KTOX_SDR, Stations.NAME_KTOX_SDR, Stations.URL_SDR, true, Stations.LABEL_UNKNOWN),
        others = emptyList(),
        fetchedAtMs = nowMs,
        error = error,
    )

    private fun IcecastMount.toStation(id: String, name: String, url: String, label: String) = StationInfo(
        id = id,
        name = name,
        url = url,
        online = isLive,
        statusLabel = label,
        nowPlaying = nowPlaying,
        description = description ?: serverName,
        genre = genre,
        bitrateKbps = bitrateKbps,
        sampleRateHz = sampleRateHz,
        channels = channels,
        listeners = listeners,
    )
}
