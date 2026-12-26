package `in`.ktox.radio.playback

import java.util.Locale

object AudioFormatText {
    fun codecName(mime: String?, codecs: String? = null): String? {
        val m = mime?.lowercase(Locale.ROOT) ?: return codecs
        return when {
            m == "audio/mpeg" || m == "audio/mpeg-l2" || m == "audio/mpeg-l1" -> "MP3"
            m == "audio/mp4a-latm" || m == "audio/aac" || m.contains("aac") -> "AAC"
            m == "audio/opus" -> "Opus"
            m == "audio/vorbis" || m == "audio/ogg" -> "Vorbis"
            m == "audio/flac" -> "FLAC"
            m.startsWith("audio/") -> m.removePrefix("audio/").uppercase(Locale.ROOT)
            else -> m
        }
    }

    fun sampleRate(hz: Int?): String? = hz?.takeIf { it > 0 }?.let {
        val khz = it / 1000.0
        if (it % 1000 == 0) "${it / 1000} kHz" else String.format(Locale.US, "%.1f kHz", khz)
    }

    fun bitrate(bps: Int?): String? = bps?.takeIf { it > 0 }?.let { "${(it + 500) / 1000} kbps" }

    fun channels(n: Int?): String? = when (n) {
        null -> null
        1 -> "Mono"
        2 -> "Stereo"
        else -> if (n > 0) "$n ch" else null
    }

    fun line(codec: String?, sampleRateHz: Int?, bitrateBps: Int?, channels: Int?): String =
        listOfNotNull(codec, sampleRate(sampleRateHz), bitrate(bitrateBps), channels(channels)).joinToString("  ·  ")
}
