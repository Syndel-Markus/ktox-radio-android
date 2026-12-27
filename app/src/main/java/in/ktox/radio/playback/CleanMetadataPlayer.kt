@file:OptIn(UnstableApi::class)

package `in`.ktox.radio.playback

import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import `in`.ktox.radio.data.TextClean

/**
 * Wraps the ExoPlayer handed to the MediaSession so the notification, lock screen, Bluetooth and Android Auto
 * see cleaned ICY metadata (HTML entities decoded, mojibake repaired, control characters stripped).
 */
class CleanMetadataPlayer(player: Player) : ForwardingPlayer(player) {

    private val wrappers = HashMap<Player.Listener, Player.Listener>()

    override fun getMediaMetadata(): MediaMetadata = cleanMetadata(super.getMediaMetadata())

    override fun addListener(listener: Player.Listener) {
        val wrapped = wrappers.getOrPut(listener) { CleaningListener(listener) }
        super.addListener(wrapped)
    }

    override fun removeListener(listener: Player.Listener) {
        val wrapped = wrappers.remove(listener) ?: listener
        super.removeListener(wrapped)
    }

    /**
     * Forwards every Player.Listener callback explicitly. (Kotlin's `by` delegation does NOT forward Java default
     * interface methods, which is all of Player.Listener, so each one is spelled out here.)
     */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    private class CleaningListener(private val d: Player.Listener) : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = d.onMediaMetadataChanged(cleanMetadata(mediaMetadata))
        override fun onEvents(player: Player, events: Player.Events) = d.onEvents(player, events)
        override fun onTimelineChanged(timeline: Timeline, reason: Int) = d.onTimelineChanged(timeline, reason)
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = d.onMediaItemTransition(mediaItem, reason)
        override fun onTracksChanged(tracks: Tracks) = d.onTracksChanged(tracks)
        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) = d.onPlaylistMetadataChanged(mediaMetadata)
        override fun onIsLoadingChanged(isLoading: Boolean) = d.onIsLoadingChanged(isLoading)
        override fun onLoadingChanged(isLoading: Boolean) = d.onLoadingChanged(isLoading)
        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) = d.onAvailableCommandsChanged(availableCommands)
        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) = d.onTrackSelectionParametersChanged(parameters)
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) = d.onPlayerStateChanged(playWhenReady, playbackState)
        override fun onPlaybackStateChanged(playbackState: Int) = d.onPlaybackStateChanged(playbackState)
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = d.onPlayWhenReadyChanged(playWhenReady, reason)
        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = d.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
        override fun onIsPlayingChanged(isPlaying: Boolean) = d.onIsPlayingChanged(isPlaying)
        override fun onRepeatModeChanged(repeatMode: Int) = d.onRepeatModeChanged(repeatMode)
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = d.onShuffleModeEnabledChanged(shuffleModeEnabled)
        override fun onPlayerError(error: PlaybackException) = d.onPlayerError(error)
        override fun onPlayerErrorChanged(error: PlaybackException?) = d.onPlayerErrorChanged(error)
        override fun onPositionDiscontinuity(reason: Int) = d.onPositionDiscontinuity(reason)
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) =
            d.onPositionDiscontinuity(oldPosition, newPosition, reason)
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = d.onPlaybackParametersChanged(playbackParameters)
        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) = d.onSeekBackIncrementChanged(seekBackIncrementMs)
        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) = d.onSeekForwardIncrementChanged(seekForwardIncrementMs)
        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) = d.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
        override fun onAudioSessionIdChanged(audioSessionId: Int) = d.onAudioSessionIdChanged(audioSessionId)
        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) = d.onAudioAttributesChanged(audioAttributes)
        override fun onVolumeChanged(volume: Float) = d.onVolumeChanged(volume)
        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) = d.onSkipSilenceEnabledChanged(skipSilenceEnabled)
        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) = d.onDeviceInfoChanged(deviceInfo)
        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) = d.onDeviceVolumeChanged(volume, muted)
        override fun onVideoSizeChanged(videoSize: VideoSize) = d.onVideoSizeChanged(videoSize)
        override fun onSurfaceSizeChanged(width: Int, height: Int) = d.onSurfaceSizeChanged(width, height)
        override fun onRenderedFirstFrame() = d.onRenderedFirstFrame()
        override fun onCues(cues: MutableList<Cue>) = d.onCues(cues)
        override fun onCues(cueGroup: CueGroup) = d.onCues(cueGroup)
        override fun onMetadata(metadata: Metadata) = d.onMetadata(metadata)

        override fun equals(other: Any?): Boolean = other is CleaningListener && other.d == d
        override fun hashCode(): Int = d.hashCode()
    }

    companion object {
        fun cleanMetadata(m: MediaMetadata): MediaMetadata {
            val title = TextClean.clean(m.title)
            val artist = TextClean.clean(m.artist)
            val station = TextClean.clean(m.station)
            val album = TextClean.clean(m.albumTitle)
            val display = TextClean.clean(m.displayTitle)
            val unchanged = title == m.title?.toString() && artist == m.artist?.toString() &&
                station == m.station?.toString() && album == m.albumTitle?.toString() &&
                display == m.displayTitle?.toString()
            if (unchanged) return m
            return m.buildUpon()
                .setTitle(title)
                .setArtist(artist)
                .setStation(station)
                .setAlbumTitle(album)
                .setDisplayTitle(display)
                .build()
        }
    }
}
