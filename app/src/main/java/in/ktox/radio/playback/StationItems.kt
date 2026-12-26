package `in`.ktox.radio.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import `in`.ktox.radio.data.StationInfo

object StationItems {
    /**
     * Title is deliberately left empty so the stream's ICY StreamTitle (current song) fills it in;
     * the station name rides in artist/station.
     */
    fun build(id: String, name: String, url: String): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setUri(url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setArtist(name)
                    .setStation(name)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                    .build(),
            )
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(url)).build())
            .build()

    fun forStation(s: StationInfo): MediaItem = build(s.id, s.name, s.url)
}
