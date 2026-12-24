package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.model.LocalSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class AudioSnapshot(
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1.0f,
    val playbackSpeed: Float = 1.0f,
    val errorMessage: String? = null
)

class BossDeeAudioPlayer(
    private val appContext: Context,
    private val onTrackCompleted: () -> Unit,
    private val onSkipNext: () -> Unit = {},
    private val onSkipPrevious: () -> Unit = {},
    private val onStopRequested: () -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _snapshot = MutableStateFlow(AudioSnapshot())
    val snapshot: StateFlow<AudioSnapshot> = _snapshot.asStateFlow()

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var noisyReceiverRegistered = false

    private val audioEffects = BossDeeAudioEffects(appContext)
    val effectsState: StateFlow<AudioEffectsState> = audioEffects.state

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var activeSong: LocalSong? = null
    private var currentVolume: Float = 1.0f
    private var currentSpeed: Float = 1.0f

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching {
                    mediaPlayer?.setVolume(currentVolume * 0.25f, currentVolume * 0.25f)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching {
                    mediaPlayer?.setVolume(currentVolume, currentVolume)
                }
            }
        }
    }

    init {
        BossDeePlaybackService.onToggleCallback = { togglePlayPause() }
        BossDeePlaybackService.onNextCallback = { onSkipNext() }
        BossDeePlaybackService.onPrevCallback = { onSkipPrevious() }
        BossDeePlaybackService.onStopCallback = { onStopRequested() }
    }

    fun playSong(song: LocalSong) {
        stopInternal()
        activeSong = song
        val source = song.uriString.trim()
        if (source.isEmpty()) {
            _snapshot.value = AudioSnapshot(
                volume = currentVolume,
                playbackSpeed = currentSpeed,
                errorMessage = "Audio file path is missing."
            )
            return
        }

        _snapshot.value = AudioSnapshot(
            playing = false,
            positionMs = 0L,
            durationMs = song.durationMs.coerceAtLeast(0L),
            volume = currentVolume,
            playbackSpeed = currentSpeed,
            errorMessage = null
        )

        requestAudioFocus()
        registerNoisyReceiver()

        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK)
                setVolume(currentVolume, currentVolume)

                if (source.startsWith("content://") || source.startsWith("file://")) {
                    setDataSource(appContext, Uri.parse(source))
                } else {
                    val f = File(source)
                    if (!f.exists()) throw IllegalStateException("File was moved or deleted.")
                    setDataSource(source)
                }

                setOnPreparedListener { mp ->
                    val realDuration = mp.duration.toLong().coerceAtLeast(song.durationMs)
                    applySpeedSafely(mp, currentSpeed)
                    audioEffects.attachToSession(mp.audioSessionId)
                    mp.start()
                    _snapshot.value = _snapshot.value.copy(
                        playing = true,
                        durationMs = realDuration,
                        playbackSpeed = currentSpeed,
                        errorMessage = null
                    )
                    BossDeePlaybackService.updateNotification(
                        appContext,
                        song.title,
                        song.artist,
                        playing = true
                    )
                    startProgressLoop()
                }

                setOnCompletionListener {
                    _snapshot.value = _snapshot.value.copy(
                        playing = false,
                        positionMs = _snapshot.value.durationMs
                    )
                    onTrackCompleted()
                }

                setOnErrorListener { _, what, extra ->
                    Log.e("BossDeeAudio", "Local MediaPlayer error what=$what extra=$extra uri=$source")
                    _snapshot.value = _snapshot.value.copy(
                        playing = false,
                        errorMessage = "Could not play this file. It may have been moved, deleted, or use an unsupported codec."
                    )
                    BossDeePlaybackService.stopService(appContext)
                    true
                }

                prepareAsync()
            }
            mediaPlayer = player
        } catch (e: Exception) {
            Log.e("BossDeeAudio", "Failed opening local file", e)
            _snapshot.value = _snapshot.value.copy(
                playing = false,
                errorMessage = "Could not open file: ${e.localizedMessage ?: "unknown error"}"
            )
        }
    }

    fun pause() {
        val mp = mediaPlayer ?: return
        val song = activeSong ?: return
        try {
            if (mp.isPlaying) {
                mp.pause()
                _snapshot.value = _snapshot.value.copy(playing = false)
                BossDeePlaybackService.updateNotification(
                    appContext, song.title, song.artist, playing = false
                )
            }
        } catch (e: Exception) {
            Log.w("BossDeeAudio", "Pause error: ${e.message}")
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        val song = activeSong ?: return
        try {
            if (mp.isPlaying) {
                pause()
            } else {
                requestAudioFocus()
                applySpeedSafely(mp, currentSpeed)
                mp.start()
                _snapshot.value = _snapshot.value.copy(playing = true, errorMessage = null)
                BossDeePlaybackService.updateNotification(
                    appContext, song.title, song.artist, playing = true
                )
                startProgressLoop()
            }
        } catch (e: Exception) {
            Log.w("BossDeeAudio", "Toggle playback error: ${e.message}")
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val max = _snapshot.value.durationMs.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, max)
        try {
            mp.seekTo(clamped.toInt())
            _snapshot.value = _snapshot.value.copy(positionMs = clamped)
        } catch (e: Exception) {
            Log.w("BossDeeAudio", "Seek error: ${e.message}")
        }
    }

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        runCatching { mediaPlayer?.setVolume(currentVolume, currentVolume) }
        _snapshot.value = _snapshot.value.copy(volume = currentVolume)
    }

    fun setPlaybackSpeed(speed: Float) {
        currentSpeed = speed.coerceIn(0.5f, 2.0f)
        mediaPlayer?.let { mp ->
            if (_snapshot.value.playing) {
                applySpeedSafely(mp, currentSpeed)
            }
        }
        _snapshot.value = _snapshot.value.copy(playbackSpeed = currentSpeed)
    }

    fun stop() {
        stopInternal()
        activeSong = null
        abandonAudioFocus()
        unregisterNoisyReceiver()
        _snapshot.value = AudioSnapshot(volume = currentVolume, playbackSpeed = currentSpeed)
        BossDeePlaybackService.stopService(appContext)
    }

    fun setEqEnabled(enabled: Boolean) = audioEffects.setEnabled(enabled)

    fun applyEqPreset(preset: EqPreset) = audioEffects.applyPreset(preset)

    fun setEqBandLevel(bandIndex: Short, levelMb: Short) = audioEffects.setBandLevel(bandIndex, levelMb)

    fun setBassBoostStrength(strength: Int) = audioEffects.setBassBoostStrength(strength)

    fun setVirtualizerStrength(strength: Int) = audioEffects.setVirtualizerStrength(strength)

    fun resetAudioEffects() = audioEffects.reset()

    fun release() {
        stop()
        audioEffects.release()
        BossDeePlaybackService.onToggleCallback = null
        BossDeePlaybackService.onNextCallback = null
        BossDeePlaybackService.onPrevCallback = null
        BossDeePlaybackService.onStopCallback = null
        scope.cancel()
    }

    private fun applySpeedSafely(mp: MediaPlayer, speed: Float) {
        try {
            val params = mp.playbackParams
            params.speed = speed
            mp.playbackParams = params
        } catch (_: Exception) {
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (hasAudioFocus) return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (!hasAudioFocus) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(audioFocusListener)
        }
        hasAudioFocus = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                try {
                    if (mp.isPlaying) {
                        val pos = mp.currentPosition.toLong().coerceAtLeast(0L)
                        val dur = mp.duration.toLong().coerceAtLeast(_snapshot.value.durationMs)
                        _snapshot.value = _snapshot.value.copy(
                            playing = true,
                            positionMs = pos,
                            durationMs = dur
                        )
                    }
                } catch (_: Exception) {
                }
                delay(250L)
            }
        }
    }

    private fun stopInternal() {
        progressJob?.cancel()
        progressJob = null
        audioEffects.releaseSession()
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }
}
