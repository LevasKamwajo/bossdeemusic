package com.example.audio

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqBand(
    val index: Short,
    val centerFreqHz: Int,
    val levelMb: Short
)

enum class EqPreset(val label: String, val ratios: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    BASS_HEAVY("Bass Heavy", listOf(0.85f, 0.55f, 0.0f, 0.15f, 0.30f)),
    HIP_HOP("Hip-Hop", listOf(0.75f, 0.40f, -0.10f, 0.25f, 0.55f)),
    CLUB_DJ("Club / DJ", listOf(0.80f, 0.35f, 0.05f, 0.35f, 0.70f)),
    VOCAL("Vocal", listOf(-0.20f, 0.10f, 0.60f, 0.45f, 0.10f)),
    ROCK("Rock", listOf(0.55f, 0.25f, -0.15f, 0.30f, 0.50f)),
    POP("Pop", listOf(-0.10f, 0.30f, 0.50f, 0.35f, -0.05f)),
    CUSTOM("Custom", emptyList())
}

data class AudioEffectsState(
    val enabled: Boolean = false,
    val supported: Boolean = true,
    val attachedToAudio: Boolean = false,
    val minBandLevelMb: Short = -1500,
    val maxBandLevelMb: Short = 1500,
    val bands: List<EqBand> = defaultBands(),
    val selectedPreset: EqPreset = EqPreset.FLAT,
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0
) {
    companion object {
        fun defaultBands(): List<EqBand> = listOf(
            EqBand(0, 60, 0),
            EqBand(1, 230, 0),
            EqBand(2, 910, 0),
            EqBand(3, 3600, 0),
            EqBand(4, 14000, 0)
        )
    }
}

fun formatFrequencyHz(hz: Int): String = when {
    hz >= 1000 -> {
        val khz = hz / 1000.0
        if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else "%.1f kHz".format(khz)
    }
    else -> "$hz Hz"
}

fun formatDbFromMb(mb: Short): String {
    val db = mb / 100f
    return if (db > 0f) "+%.1f dB".format(db) else "%.1f dB".format(db)
}

class BossDeeAudioEffects(appContext: Context) {

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<AudioEffectsState> = _state.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    fun attachToSession(audioSessionId: Int) {
        releaseSession()
        if (audioSessionId <= 0) return

        var anySupported = false
        val current = _state.value

        try {
            val eq = Equalizer(0, audioSessionId)
            val numBands = eq.numberOfBands.toInt().coerceAtLeast(0)
            val range = eq.bandLevelRange
            val minMb = range.getOrNull(0) ?: (-1500).toShort()
            val maxMb = range.getOrNull(1) ?: 1500.toShort()

            val deviceBands = (0 until numBands).map { i ->
                val idx = i.toShort()
                val freqHz = (eq.getCenterFreq(idx) / 1000).coerceAtLeast(20)
                val savedLevel = current.bands.getOrNull(i)?.levelMb ?: 0.toShort()
                EqBand(
                    index = idx,
                    centerFreqHz = freqHz,
                    levelMb = savedLevel.coerceIn(minMb, maxMb)
                )
            }

            eq.enabled = current.enabled
            if (current.enabled) {
                deviceBands.forEach { band ->
                    runCatching { eq.setBandLevel(band.index, band.levelMb) }
                }
            }
            equalizer = eq
            anySupported = true

            _state.value = _state.value.copy(
                minBandLevelMb = minMb,
                maxBandLevelMb = maxMb,
                bands = if (deviceBands.isNotEmpty()) deviceBands else current.bands,
                supported = true,
                attachedToAudio = true
            )
        } catch (e: Exception) {
            Log.w(TAG, "Equalizer unavailable: ${e.message}")
        }

        try {
            val bb = BassBoost(0, audioSessionId)
            if (bb.strengthSupported) {
                bb.setStrength(current.bassBoostStrength.coerceIn(0, 1000).toShort())
            }
            bb.enabled = current.enabled
            bassBoost = bb
            anySupported = true
        } catch (e: Exception) {
            Log.w(TAG, "BassBoost unavailable: ${e.message}")
        }

        try {
            val virt = Virtualizer(0, audioSessionId)
            if (virt.strengthSupported) {
                virt.setStrength(current.virtualizerStrength.coerceIn(0, 1000).toShort())
            }
            virt.enabled = current.enabled
            virtualizer = virt
            anySupported = true
        } catch (e: Exception) {
            Log.w(TAG, "Virtualizer unavailable: ${e.message}")
        }

        if (!anySupported) {
            _state.value = _state.value.copy(supported = false, attachedToAudio = false)
        } else {
            _state.value = _state.value.copy(supported = true, attachedToAudio = true)
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(enabled = enabled)
        applyAllToHardware()
        saveState()
    }

    fun applyPreset(preset: EqPreset) {
        if (preset == EqPreset.CUSTOM) return
        val current = _state.value
        val maxAbs = maxOf(kotlin.math.abs(current.minBandLevelMb.toInt()), kotlin.math.abs(current.maxBandLevelMb.toInt()))
        val newBands = current.bands.mapIndexed { idx, band ->
            val ratio = if (preset.ratios.isEmpty()) {
                0f
            } else {
                val mappedIdx = ((idx.toFloat() / current.bands.lastIndex.coerceAtLeast(1)) * preset.ratios.lastIndex)
                    .toInt()
                    .coerceIn(0, preset.ratios.lastIndex)
                preset.ratios[mappedIdx]
            }
            val level = (ratio * maxAbs).toInt()
                .coerceIn(current.minBandLevelMb.toInt(), current.maxBandLevelMb.toInt())
                .toShort()
            band.copy(levelMb = level)
        }

        val suggestedBass = when (preset) {
            EqPreset.BASS_HEAVY -> 800
            EqPreset.HIP_HOP -> 650
            EqPreset.CLUB_DJ -> 700
            EqPreset.ROCK -> 400
            EqPreset.POP -> 250
            EqPreset.VOCAL -> 0
            EqPreset.FLAT -> 0
            EqPreset.CUSTOM -> current.bassBoostStrength
        }

        _state.value = current.copy(
            enabled = true,
            selectedPreset = preset,
            bands = newBands,
            bassBoostStrength = suggestedBass
        )
        applyAllToHardware()
        saveState()
    }

    fun setBandLevel(bandIndex: Short, levelMb: Short) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minBandLevelMb, current.maxBandLevelMb)
        val updatedBands = current.bands.map { band ->
            if (band.index == bandIndex) band.copy(levelMb = clamped) else band
        }
        _state.value = current.copy(
            enabled = true,
            selectedPreset = EqPreset.CUSTOM,
            bands = updatedBands
        )
        runCatching {
            equalizer?.enabled = true
            equalizer?.setBandLevel(bandIndex, clamped)
        }
        applyAllToHardware()
        saveState()
    }

    fun setBassBoostStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.value = _state.value.copy(
            enabled = true,
            bassBoostStrength = clamped
        )
        runCatching {
            bassBoost?.enabled = true
            if (bassBoost?.strengthSupported == true) {
                bassBoost?.setStrength(clamped.toShort())
            }
        }
        saveState()
    }

    fun setVirtualizerStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.value = _state.value.copy(
            enabled = true,
            virtualizerStrength = clamped
        )
        runCatching {
            virtualizer?.enabled = true
            if (virtualizer?.strengthSupported == true) {
                virtualizer?.setStrength(clamped.toShort())
            }
        }
        saveState()
    }

    fun reset() {
        val current = _state.value
        _state.value = current.copy(
            enabled = false,
            selectedPreset = EqPreset.FLAT,
            bands = current.bands.map { it.copy(levelMb = 0) },
            bassBoostStrength = 0,
            virtualizerStrength = 0
        )
        applyAllToHardware()
        saveState()
    }

    fun releaseSession() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        _state.value = _state.value.copy(attachedToAudio = false)
    }

    fun release() {
        releaseSession()
    }

    private fun applyAllToHardware() {
        val current = _state.value
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = current.enabled
                current.bands.forEach { band ->
                    val clamped = band.levelMb.coerceIn(current.minBandLevelMb, current.maxBandLevelMb)
                    eq.setBandLevel(band.index, clamped)
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    bb.setStrength(current.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
                bb.enabled = current.enabled
            }
        }
        runCatching {
            virtualizer?.let { virt ->
                if (virt.strengthSupported) {
                    virt.setStrength(current.virtualizerStrength.coerceIn(0, 1000).toShort())
                }
                virt.enabled = current.enabled
            }
        }
    }

    private fun loadInitialState(): AudioEffectsState {
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val presetName = prefs.getString(KEY_PRESET, EqPreset.FLAT.name) ?: EqPreset.FLAT.name
        val preset = EqPreset.entries.firstOrNull { it.name == presetName } ?: EqPreset.FLAT
        val bass = prefs.getInt(KEY_BASS, 0).coerceIn(0, 1000)
        val virt = prefs.getInt(KEY_VIRTUALIZER, 0).coerceIn(0, 1000)
        val savedLevelsRaw = prefs.getString(KEY_BAND_LEVELS, "").orEmpty()
        val savedLevels = savedLevelsRaw.split(",").mapNotNull { it.toShortOrNull() }
        val defaults = AudioEffectsState.defaultBands()
        val bands = defaults.mapIndexed { idx, band ->
            val level = savedLevels.getOrNull(idx) ?: 0.toShort()
            band.copy(levelMb = level.coerceIn(-1500, 1500))
        }
        return AudioEffectsState(
            enabled = enabled,
            selectedPreset = preset,
            bands = bands,
            bassBoostStrength = bass,
            virtualizerStrength = virt
        )
    }

    private fun saveState() {
        val current = _state.value
        prefs.edit()
            .putBoolean(KEY_ENABLED, current.enabled)
            .putString(KEY_PRESET, current.selectedPreset.name)
            .putInt(KEY_BASS, current.bassBoostStrength)
            .putInt(KEY_VIRTUALIZER, current.virtualizerStrength)
            .putString(KEY_BAND_LEVELS, current.bands.joinToString(",") { it.levelMb.toString() })
            .apply()
    }

    companion object {
        private const val TAG = "BossDeeAudioFX"
        private const val PREFS_NAME = "bossdee_audio_fx"
        private const val KEY_ENABLED = "eq_enabled"
        private const val KEY_PRESET = "eq_preset"
        private const val KEY_BASS = "bass_boost_strength"
        private const val KEY_VIRTUALIZER = "virtualizer_strength"
        private const val KEY_BAND_LEVELS = "eq_band_levels"
    }
}
