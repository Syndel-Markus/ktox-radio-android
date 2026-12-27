@file:OptIn(UnstableApi::class)

package `in`.ktox.radio.playback

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.getSystemService
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.metadata.icy.IcyHeaders
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import `in`.ktox.radio.MainActivity
import `in`.ktox.radio.data.KtoxLiveMode
import `in`.ktox.radio.data.StationDirectory
import `in`.ktox.radio.data.Stations
import `in`.ktox.radio.data.StatusRepository
import `in`.ktox.radio.data.TextClean
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Foreground media service: owns the ExoPlayer + MediaSession (lock screen / notification / Bluetooth controls),
 * reconnects with backoff, follows network changes, and handles the KTOX-Live -> /stream fallback.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private var connectivity: ConnectivityManager? = null

    private var reconnectAttempt = 0
    private var reconnectRunnable: Runnable? = null
    private var reconnectStatus = "Reconnecting…"
    private var pausedAtMs = 0L
    private var lastNetwork: Network? = null
    private var networkWasLost = false

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == BufferSettings.KEY_BUFFER_MS) handler.post { rebuildPlayer() }
    }

    private val fallbackPoll = Runnable { pollForLive() }
    private val networkReconnect = Runnable { reconnectNow("Network changed") }

    override fun onCreate() {
        super.onCreate()
        prefs = BufferSettings.prefs(this)
        player = buildPlayer()
        val activityIntent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val sessionActivity = PendingIntent.getActivity(
            this, 0, activityIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, CleanMetadataPlayer(player))
            .setCallback(SessionCallback())
            .setSessionActivity(sessionActivity)
            .build()
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        registerNetworkCallback()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = mediaSession?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        reconnectRunnable = null
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        unregisterNetworkCallback()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        io.shutdownNow()
        PlaybackStore.reset()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- player

    private fun buildPlayer(): ExoPlayer {
        val bufferMs = BufferSettings.get(this)
        val p = BufferConfig.paramsFor(bufferMs)
        check(BufferConfig.isValid(p)) { "Invalid buffer params $p" }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(p.minBufferMs, p.maxBufferMs, p.bufferForPlaybackMs, p.bufferForPlaybackAfterRebufferMs)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(3))
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        return ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also {
                it.addListener(playerListener)
                it.addAnalyticsListener(analyticsListener)
            }
    }

    /** Buffer setting changed: swap in a player with the new LoadControl and resume the same stream. */
    private fun rebuildPlayer() {
        val old = player
        val item = old.currentMediaItem
        val wanted = old.playWhenReady && item != null
        cancelReconnect()
        val fresh = buildPlayer()
        mediaSession?.player = CleanMetadataPlayer(fresh)
        player = fresh
        old.removeListener(playerListener)
        old.removeAnalyticsListener(analyticsListener)
        old.release()
        if (item != null) {
            resetFormat()
            fresh.setMediaItem(item)
            fresh.prepare()
            fresh.playWhenReady = wanted
        }
        publish()
    }

    private fun load(item: MediaItem) {
        resetFormat()
        player.setMediaItem(item)
        player.prepare()
        player.play()
    }

    // ---------------------------------------------------------------- station resolution

    private inner class SessionCallback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            cancelReconnect()
            reconnectAttempt = 0
            return Futures.immediateFuture(mediaItems.map { resolve(it) }.toMutableList())
        }
    }

    private fun resolve(item: MediaItem): MediaItem {
        if (item.mediaId == Stations.ID_KTOX_LIVE) {
            return StationItems.build(Stations.ID_KTOX_LIVE, Stations.NAME_KTOX_LIVE, ktoxLiveUrlFor(StatusRepository.directory.value, false))
        }
        val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri ?: return item
        val name = TextClean.clean(item.mediaMetadata.station) ?: TextClean.clean(item.mediaMetadata.artist) ?: item.mediaId
        return StationItems.build(item.mediaId, name, uri.toString())
    }

    private fun ktoxLiveUrlFor(dir: StationDirectory?, liveJustFailed: Boolean): String = when (dir?.ktoxLiveMode) {
        KtoxLiveMode.LIVE -> Stations.URL_LIVE
        KtoxLiveMode.FALLBACK, KtoxLiveMode.OFFLINE -> Stations.URL_FALLBACK
        // Status unknown: try live first; if it just failed, use the Auto-DJ fallback.
        KtoxLiveMode.UNKNOWN, null -> if (liveJustFailed) Stations.URL_FALLBACK else Stations.URL_LIVE
    }

    private fun currentUrl(): String? = player.currentMediaItem?.localConfiguration?.uri?.toString()
    private fun isKtoxLiveItem() = player.currentMediaItem?.mediaId == Stations.ID_KTOX_LIVE
    private fun isOnLiveMount() = currentUrl() == Stations.URL_LIVE

    // ---------------------------------------------------------------- listeners

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> reconnectAttempt = 0
                Player.STATE_ENDED -> if (player.playWhenReady) scheduleReconnect(liveFailed = isOnLiveMount())
                else -> Unit
            }
            publish()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) reconnectAttempt = 0
            publish()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) {
                pausedAtMs = SystemClock.elapsedRealtime()
                cancelReconnect()
                handler.removeCallbacks(fallbackPoll)
            } else {
                val pausedFor = if (pausedAtMs > 0) SystemClock.elapsedRealtime() - pausedAtMs else 0L
                pausedAtMs = 0L
                // A live stream paused for a while has a stale buffer; jump back to "now".
                if (pausedFor > STALE_PAUSE_MS && player.currentMediaItem != null) handler.post { reconnectNow("Resuming live") }
                scheduleFallbackPoll()
            }
            publish()
        }

        override fun onPlayerError(error: PlaybackException) {
            scheduleReconnect(liveFailed = isOnLiveMount())
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            PlaybackStore.update { it.copy(title = null) }
            publish()
            scheduleFallbackPoll()
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            val t = TextClean.clean(mediaMetadata.title)
            if (t != null) PlaybackStore.update { it.copy(title = t) }
        }

        override fun onMetadata(metadata: Metadata) {
            for (i in 0 until metadata.length()) {
                when (val e = metadata.get(i)) {
                    is IcyInfo -> TextClean.clean(e.title)?.let { t -> PlaybackStore.update { it.copy(title = t) } }
                    is IcyHeaders -> if (e.bitrate > 0) PlaybackStore.update { it.copy(bitrateBps = it.bitrateBps ?: e.bitrate) }
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            for (group in tracks.groups) {
                if (group.type != C.TRACK_TYPE_AUDIO) continue
                for (i in 0 until group.length) if (group.isTrackSelected(i)) applyFormat(group.getTrackFormat(i))
            }
        }
    }

    /** Catches mid-stream codec / sample-rate / bitrate changes (e.g. when Icecast swaps sources). */
    private val analyticsListener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) = applyFormat(format)
    }

    private fun applyFormat(format: Format) {
        val bitrate = listOf(format.bitrate, format.averageBitrate, format.peakBitrate).firstOrNull { it > 0 }
        PlaybackStore.update {
            it.copy(
                codec = AudioFormatText.codecName(format.sampleMimeType, format.codecs) ?: it.codec,
                sampleRateHz = format.sampleRate.takeIf { r -> r > 0 } ?: it.sampleRateHz,
                bitrateBps = bitrate ?: it.bitrateBps,
                channels = format.channelCount.takeIf { c -> c > 0 } ?: it.channels,
            )
        }
    }

    private fun resetFormat() {
        PlaybackStore.update { it.copy(codec = null, sampleRateHz = null, bitrateBps = null, channels = null, title = null) }
    }

    // ---------------------------------------------------------------- reconnect

    private fun scheduleReconnect(liveFailed: Boolean) {
        if (!player.playWhenReady || player.currentMediaItem == null) {
            publish(); return
        }
        if (reconnectRunnable != null) return
        reconnectAttempt++
        val delay = ReconnectPolicy.delayMsForAttempt(reconnectAttempt)
        reconnectStatus = "Reconnecting in ${delay / 1000}s… (attempt $reconnectAttempt)"
        val r = Runnable {
            reconnectRunnable = null
            reconnectNow("Retry", liveFailed)
        }
        reconnectRunnable = r
        handler.postDelayed(r, delay)
        publish()
    }

    private fun cancelReconnect() {
        reconnectRunnable?.let { handler.removeCallbacks(it) }
        reconnectRunnable = null
        handler.removeCallbacks(networkReconnect)
    }

    private fun reconnectNow(@Suppress("UNUSED_PARAMETER") reason: String, liveFailed: Boolean = false) {
        cancelReconnect()
        val item = player.currentMediaItem ?: return
        if (!player.playWhenReady) return
        reconnectStatus = "Reconnecting…"
        PlaybackStore.update { it.copy(status = reconnectStatus, reconnecting = true) }
        if (item.mediaId != Stations.ID_KTOX_LIVE) {
            load(item); return
        }
        // KTOX Live: re-check status-json so we pick /KTOX-Live when it's up, or the /stream Auto-DJ fallback.
        io.execute {
            val dir = StatusRepository.fetchBlocking()
            handler.post {
                if (!isKtoxLiveItem() || !player.playWhenReady) return@post
                val url = ktoxLiveUrlFor(dir, liveFailed)
                load(StationItems.build(Stations.ID_KTOX_LIVE, Stations.NAME_KTOX_LIVE, url))
            }
        }
    }

    /** While KTOX Live is on the Auto-DJ fallback, watch for the live show and switch over when it starts. */
    private fun scheduleFallbackPoll() {
        handler.removeCallbacks(fallbackPoll)
        if (isKtoxLiveItem() && !isOnLiveMount() && player.playWhenReady) handler.postDelayed(fallbackPoll, FALLBACK_POLL_MS)
    }

    private fun pollForLive() {
        if (!isKtoxLiveItem() || isOnLiveMount() || !player.playWhenReady) return
        io.execute {
            val dir = StatusRepository.fetchBlocking()
            handler.post {
                if (dir.ktoxLiveMode == KtoxLiveMode.LIVE && isKtoxLiveItem() && !isOnLiveMount() && player.playWhenReady) {
                    load(StationItems.build(Stations.ID_KTOX_LIVE, Stations.NAME_KTOX_LIVE, Stations.URL_LIVE))
                } else {
                    scheduleFallbackPoll()
                }
            }
        }
    }

    // ---------------------------------------------------------------- network

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post { onNetworkAvailable(network) }
        }

        override fun onLost(network: Network) {
            handler.post {
                if (network == lastNetwork) {
                    lastNetwork = null
                    networkWasLost = true
                }
            }
        }
    }

    private fun onNetworkAvailable(network: Network) {
        val previous = lastNetwork
        lastNetwork = network
        val switched = previous != null && previous != network
        val returned = previous == null && networkWasLost
        networkWasLost = false
        if (!player.playWhenReady || player.currentMediaItem == null) return
        val struggling = reconnectRunnable != null || player.playerError != null ||
            player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED
        if (switched || returned || struggling) {
            // Wi-Fi <-> cellular switch or network back: the old socket is dead, reconnect right away.
            cancelReconnect()
            handler.postDelayed(networkReconnect, 750)
        }
    }

    private fun registerNetworkCallback() {
        connectivity = getSystemService<ConnectivityManager>()
        try {
            connectivity?.registerDefaultNetworkCallback(networkCallback)
        } catch (e: RuntimeException) {
            connectivity = null
        }
    }

    private fun unregisterNetworkCallback() {
        try {
            connectivity?.unregisterNetworkCallback(networkCallback)
        } catch (_: RuntimeException) {
        }
        connectivity = null
    }

    // ---------------------------------------------------------------- UI state

    private fun publish() {
        val item = player.currentMediaItem
        val id = item?.mediaId
        val status = when {
            item == null -> "Stopped"
            reconnectRunnable != null -> reconnectStatus
            player.playerError != null -> "Connection error"
            player.playbackState == Player.STATE_BUFFERING -> if (player.playWhenReady) "Buffering…" else "Paused"
            player.playbackState == Player.STATE_READY -> when {
                player.isPlaying -> "Playing"
                player.playWhenReady && player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "Paused (audio focus)"
                else -> "Paused"
            }
            player.playbackState == Player.STATE_ENDED -> "Stream ended"
            else -> "Stopped"
        }
        val mode = when (id) {
            null -> null
            Stations.ID_KTOX_LIVE -> if (isOnLiveMount()) Stations.LABEL_LIVE else Stations.LABEL_FALLBACK
            Stations.ID_KTOX_SDR -> "SDR"
            else -> "Stream"
        }
        PlaybackStore.update {
            it.copy(
                stationId = id,
                stationName = TextClean.clean(item?.mediaMetadata?.station) ?: TextClean.clean(item?.mediaMetadata?.artist),
                modeLabel = mode,
                status = status,
                isPlaying = player.isPlaying,
                active = item != null && player.playWhenReady && player.playbackState != Player.STATE_IDLE || reconnectRunnable != null,
                reconnecting = reconnectRunnable != null,
                url = currentUrl(),
            )
        }
    }

    companion object {
        const val USER_AGENT = "KTOXRadio/1.0"
        private const val STALE_PAUSE_MS = 30_000L
        private const val FALLBACK_POLL_MS = 30_000L
    }
}
