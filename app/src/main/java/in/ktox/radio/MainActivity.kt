package `in`.ktox.radio

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.common.util.concurrent.ListenableFuture
import `in`.ktox.radio.data.KtoxLiveMode
import `in`.ktox.radio.data.StationDirectory
import `in`.ktox.radio.data.StationInfo
import `in`.ktox.radio.data.Stations
import `in`.ktox.radio.data.StatusRepository
import `in`.ktox.radio.playback.AudioFormatText
import `in`.ktox.radio.playback.BufferConfig
import `in`.ktox.radio.playback.BufferSettings
import `in`.ktox.radio.playback.PlaybackService
import `in`.ktox.radio.playback.PlaybackStore
import `in`.ktox.radio.playback.PlaybackUiState
import `in`.ktox.radio.playback.StationItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var pendingPlay: StationInfo? = null
    private var directory: StationDirectory? = null

    private lateinit var btnRefresh: ImageButton
    private lateinit var npStation: TextView
    private lateinit var npMode: TextView
    private lateinit var npTitle: TextView
    private lateinit var npFormat: TextView
    private lateinit var npStatus: TextView
    private lateinit var npBuffer: TextView
    private lateinit var npStop: MaterialButton
    private lateinit var cardLive: View
    private lateinit var cardSdr: View
    private lateinit var otherContainer: LinearLayout
    private lateinit var otherEmpty: TextView
    private lateinit var lastUpdated: TextView

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            pendingPlay?.let { pendingPlay = null; startStation(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnRefresh = findViewById(R.id.btnRefresh)
        npStation = findViewById(R.id.npStation)
        npMode = findViewById(R.id.npMode)
        npTitle = findViewById(R.id.npTitle)
        npFormat = findViewById(R.id.npFormat)
        npStatus = findViewById(R.id.npStatus)
        npBuffer = findViewById(R.id.npBuffer)
        npStop = findViewById(R.id.npStop)
        cardLive = findViewById(R.id.cardLive)
        cardSdr = findViewById(R.id.cardSdr)
        otherContainer = findViewById(R.id.otherContainer)
        otherEmpty = findViewById(R.id.otherEmpty)
        lastUpdated = findViewById(R.id.lastUpdated)

        btnRefresh.setOnClickListener { lifecycleScope.launch { refresh() } }
        findViewById<ImageButton>(R.id.btnBuffer).setOnClickListener { showBufferDialog() }
        npBuffer.setOnClickListener { showBufferDialog() }
        npStop.setOnClickListener { stopPlayback() }

        renderDirectory(StatusRepository.directory.value)
        renderPlayback(PlaybackStore.state.value)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    while (isActive) {
                        refresh()
                        delay(REFRESH_MS)
                    }
                }
                launch { StatusRepository.directory.collect { renderDirectory(it) } }
                launch { PlaybackStore.state.collect { renderPlayback(it) } }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    private suspend fun refresh() {
        btnRefresh.isEnabled = false
        btnRefresh.alpha = 0.4f
        withContext(Dispatchers.IO) { StatusRepository.fetchBlocking() }
        btnRefresh.isEnabled = true
        btnRefresh.alpha = 1f
    }

    // ------------------------------------------------------------ playback commands

    private fun withController(block: (MediaController) -> Unit) {
        val f = controllerFuture ?: return
        f.addListener({
            val c = try { f.get() } catch (e: Exception) { null }
            if (c != null) block(c)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun onStationClicked(s: StationInfo) {
        val st = PlaybackStore.state.value
        if (st.stationId == s.id && st.active) stopPlayback() else play(s)
    }

    private fun play(s: StationInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            val prefs = BufferSettings.prefs(this)
            if (!prefs.getBoolean(KEY_ASKED_NOTIF, false)) {
                prefs.edit().putBoolean(KEY_ASKED_NOTIF, true).apply()
                pendingPlay = s
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        startStation(s)
    }

    private fun startStation(s: StationInfo) = withController { c ->
        c.setMediaItem(StationItems.forStation(s))
        c.prepare()
        c.play()
    }

    private fun stopPlayback() = withController { c ->
        c.pause()
        c.stop()
    }

    // ------------------------------------------------------------ rendering

    private fun renderDirectory(dir: StationDirectory?) {
        directory = dir
        val st = PlaybackStore.state.value
        if (dir == null) {
            lastUpdated.setText(R.string.loading)
            return
        }
        val liveColor = when (dir.ktoxLiveMode) {
            KtoxLiveMode.LIVE -> color(R.color.ktox_crimson_bright)
            KtoxLiveMode.FALLBACK -> color(R.color.ktox_toxic)
            KtoxLiveMode.OFFLINE -> color(R.color.ktox_muted)
            KtoxLiveMode.UNKNOWN -> color(R.color.ktox_amber)
        }
        bindStation(cardLive, dir.ktoxLive, liveColor, st)
        val sdrColor = when {
            dir.sdr.statusLabel == Stations.LABEL_UNKNOWN -> color(R.color.ktox_amber)
            dir.sdr.online -> color(R.color.ktox_toxic)
            else -> color(R.color.ktox_muted)
        }
        bindStation(cardSdr, dir.sdr, sdrColor, st)

        otherContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (s in dir.others) {
            val v = inflater.inflate(R.layout.item_station, otherContainer, false)
            bindStation(v, s, color(R.color.ktox_toxic), st)
            otherContainer.addView(v)
        }
        otherEmpty.visibility = if (dir.others.isEmpty()) View.VISIBLE else View.GONE

        val time = DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(dir.fetchedAtMs))
        lastUpdated.text = if (dir.error == null) {
            getString(R.string.updated_at, time, dir.serverId ?: "Icecast")
        } else {
            getString(R.string.update_failed, time, dir.error)
        }
    }

    private fun bindStation(card: View, s: StationInfo, badgeColor: Int, st: PlaybackUiState) {
        card.findViewById<TextView>(R.id.stationName).text = s.name
        styleBadge(card.findViewById(R.id.stationBadge), s.statusLabel, badgeColor)
        card.findViewById<TextView>(R.id.stationNowPlaying).apply {
            text = s.nowPlaying ?: if (s.online) getString(R.string.no_title) else s.statusLabel
        }
        val details = listOfNotNull(
            s.genre,
            AudioFormatText.line(null, s.sampleRateHz, s.bitrateKbps?.times(1000), s.channels).ifBlank { null },
            if (s.online && s.listeners >= 0 && s.statusLabel != Stations.LABEL_UNKNOWN) resources.getQuantityString(R.plurals.listeners, s.listeners, s.listeners) else null,
        ).joinToString("  ·  ")
        card.findViewById<TextView>(R.id.stationDetails).apply {
            text = details
            visibility = if (details.isBlank()) View.GONE else View.VISIBLE
        }
        val playing = st.stationId == s.id && st.active
        card.findViewById<MaterialButton>(R.id.stationPlay).apply {
            setIconResource(if (playing) R.drawable.ic_stop else R.drawable.ic_play)
            contentDescription = getString(if (playing) R.string.stop else R.string.play_station, s.name)
            setOnClickListener { onStationClicked(s) }
        }
        card.setOnClickListener { onStationClicked(s) }
    }

    private fun renderPlayback(st: PlaybackUiState) {
        npStation.text = st.stationName ?: getString(R.string.nothing_playing)
        if (st.modeLabel != null) {
            npMode.visibility = View.VISIBLE
            val c = when (st.modeLabel) {
                Stations.LABEL_LIVE -> color(R.color.ktox_crimson_bright)
                else -> color(R.color.ktox_toxic)
            }
            styleBadge(npMode, st.modeLabel, c)
        } else {
            npMode.visibility = View.GONE
        }
        val dirTitle = directory?.let { d ->
            when (st.stationId) {
                Stations.ID_KTOX_LIVE -> d.ktoxLive.nowPlaying
                Stations.ID_KTOX_SDR -> d.sdr.nowPlaying
                null -> null
                else -> d.others.firstOrNull { it.id == st.stationId }?.nowPlaying
            }
        }
        npTitle.text = st.title ?: dirTitle ?: if (st.stationId == null) getString(R.string.tap_to_play) else "—"
        val fmt = AudioFormatText.line(st.codec, st.sampleRateHz, st.bitrateBps, st.channels)
        npFormat.text = fmt
        npFormat.visibility = if (fmt.isBlank()) View.GONE else View.VISIBLE
        npStatus.text = st.status
        npStatus.setTextColor(
            when {
                st.reconnecting -> color(R.color.ktox_amber)
                st.isPlaying -> color(R.color.ktox_toxic)
                else -> color(R.color.ktox_muted)
            },
        )
        npBuffer.text = getString(R.string.buffer_label, BufferConfig.label(BufferSettings.get(this)))
        npStop.visibility = if (st.active) View.VISIBLE else View.GONE
        renderDirectoryButtons(st)
    }

    private fun renderDirectoryButtons(st: PlaybackUiState) {
        val dir = directory ?: return
        val pairs = mutableListOf(cardLive to dir.ktoxLive, cardSdr to dir.sdr)
        for (i in 0 until otherContainer.childCount) dir.others.getOrNull(i)?.let { pairs += otherContainer.getChildAt(i) to it }
        for ((card, s) in pairs) {
            val playing = st.stationId == s.id && st.active
            card.findViewById<MaterialButton>(R.id.stationPlay)?.apply {
                setIconResource(if (playing) R.drawable.ic_stop else R.drawable.ic_play)
                contentDescription = getString(if (playing) R.string.stop else R.string.play_station, s.name)
            }
        }
    }

    private fun styleBadge(tv: TextView, text: String, c: Int) {
        tv.text = text
        tv.setTextColor(c)
        val d = resources.displayMetrics.density
        tv.background = GradientDrawable().apply {
            cornerRadius = 4 * d
            setStroke((1 * d).roundToInt().coerceAtLeast(1), c)
            setColor((c and 0x00FFFFFF) or 0x26000000)
        }
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)

    // ------------------------------------------------------------ buffer setting

    private fun showBufferDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_buffer, null as ViewGroup?)
        val value = view.findViewById<TextView>(R.id.bufferValue)
        val chips = view.findViewById<ChipGroup>(R.id.bufferPresets)
        val slider = view.findViewById<Slider>(R.id.bufferSlider)
        var selected = BufferSettings.get(this)

        fun sync(fromSlider: Boolean) {
            value.text = BufferConfig.label(selected)
            if (!fromSlider) slider.value = (selected / 1000f).coerceIn(slider.valueFrom, slider.valueTo)
            for (i in 0 until chips.childCount) {
                val chip = chips.getChildAt(i) as Chip
                chip.isChecked = chip.tag == selected
            }
        }

        val chipColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(color(R.color.ktox_crimson), color(R.color.ktox_surface_high)),
        )
        for (ms in BufferConfig.PRESETS_MS) {
            val chip = Chip(this).apply {
                text = BufferConfig.label(ms)
                tag = ms
                isCheckable = true
                chipBackgroundColor = chipColors
                setTextColor(color(R.color.ktox_text))
                setOnClickListener {
                    selected = ms
                    sync(false)
                }
            }
            chips.addView(chip)
        }
        slider.addOnChangeListener { _, v, fromUser ->
            if (fromUser) {
                selected = (v * 1000).roundToInt()
                sync(true)
            }
        }
        sync(false)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.buffer_title)
            .setView(view)
            .setPositiveButton(R.string.apply) { _, _ ->
                BufferSettings.set(this, selected)
                renderPlayback(PlaybackStore.state.value)
            }
            .setNeutralButton(R.string.reset_default) { _, _ ->
                BufferSettings.set(this, BufferConfig.DEFAULT_MS)
                renderPlayback(PlaybackStore.state.value)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        private const val REFRESH_MS = 15_000L
        private const val KEY_ASKED_NOTIF = "asked_notification_permission"
    }
}
