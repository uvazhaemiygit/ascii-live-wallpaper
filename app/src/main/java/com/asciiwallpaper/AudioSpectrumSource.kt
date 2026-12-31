package com.asciiwallpaper

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Optional real audio source for the WAVES spectrum and the Nothing 2a/3a
 * music-loudness gauge.
 *
 * Android's [Visualizer] effect can report the frequency content and the
 * measured RMS level of the global output mix. It is not an AudioRecord or a
 * microphone capture, but the platform protects it with the RECORD_AUDIO
 * permission; the user explicitly opts in from the settings and the microphone
 * is never opened. Session 0 (the output mix) additionally needs
 * MODIFY_AUDIO_SETTINGS.
 *
 * The spectrum uses normalized FFT data, which is independent of the device's
 * media volume. For the Nothing 2a/3a gauge the measured RMS is used instead:
 * Visualizer measures the already volume-scaled output, so the current media
 * attenuation (from AudioManager.getStreamVolumeDb on API 28+) is added back
 * before mapping it to a 0..1 loudness value. This makes the gauge follow the
 * actual loudness and bass content of the track rather than the phone's volume
 * setting. On API 19-27 a conservative AOSP-style -58 dB..0 dB curve is used.
 *
 * Visualizer support varies between OEMs, and some Android releases restrict
 * the global output mix. [start] therefore returns false instead of throwing;
 * the renderer then keeps its permission-free procedural fallback.
 */
class AudioSpectrumSource(private val context: Context?) {
    companion object {
        const val BAND_COUNT = 12

        private const val TAG = "AsciiSpectrum"
        private const val MIN_HZ = 55f
        private const val MAX_HZ = 16_000f
        // A component byte pair is at most sqrt(128^2 + 128^2).
        private const val FFT_COMPONENT_SCALE = 181f
        private const val NOISE_FLOOR = 0.025f
        private const val OUTPUT_GAMMA = 0.62f
        private const val MIN_AGC_REFERENCE = 0.16f
        private const val FFT_STALE_MILLIS = 1_500L
        private const val SIGNAL_STALE_MILLIS = 2_000L
        private const val MIN_SIGNAL_LEVEL = 0.012f
        private const val MIN_OUTPUT_LEVEL = 0.002f

        // Loudness gauge. Visualizer's RMS measurement is reported in mB
        // (2000 * log10(rms / 32767)); its floor is -9600 mB.
        private const val MEASUREMENT_FLOOR_MB = -9_400
        private const val LOUDNESS_POLL_MILLIS = 66L
        private const val VOLUME_POLL_MILLIS = 250L
        private const val DEVICE_POLL_MILLIS = 2_000L
        // Typical mastered music has RMS around -15..-9 dBFS. Multiplying the
        // linear amplitude by 3.4 maps that to roughly 0.6..1.0, while quiet
        // passages around -35 dBFS stay near 0.05 and digital silence maps to 0.
        private const val LOUDNESS_RMS_GAIN = 3.4f
        private const val LOUDNESS_GATE_DB = -62f
        private const val LOUDNESS_MIN_LEVEL = 0.003f
        // Very low system volume cannot be compensated reliably in an 8-bit
        // capture. Capping the compensation avoids turning the quantization
        // floor into a fake full-scale loudness value.
        private const val MIN_COMPENSATED_VOLUME_DB = -50f
        private const val MAX_COMPENSATED_VOLUME_DB = 12f

        // AudioDeviceInfo was added in API 23. These numeric constants keep
        // the pre-API-23 code path free of any reference to that class, which
        // matters for Android 4.4 (Dalvik) verification.
        private const val DEVICE_TYPE_UNKNOWN = 0
        private const val DEVICE_TYPE_BUILTIN_EARPIECE = 1
        private const val DEVICE_TYPE_BUILTIN_SPEAKER = 2
        private const val DEVICE_TYPE_WIRED_HEADSET = 3
        private const val DEVICE_TYPE_WIRED_HEADPHONES = 4
        private const val DEVICE_TYPE_BLUETOOTH_SCO = 7
        private const val DEVICE_TYPE_BLUETOOTH_A2DP = 8
        private const val DEVICE_TYPE_USB_DEVICE = 11
        private const val DEVICE_TYPE_USB_ACCESSORY = 12
        private const val DEVICE_TYPE_TELEPHONY = 18
        private const val DEVICE_TYPE_USB_HEADSET = 22
        private const val DEVICE_TYPE_BUILTIN_SPEAKER_SAFE = 24
        private const val DEVICE_TYPE_BLE_HEADSET = 26
        private const val DEVICE_TYPE_BLE_SPEAKER = 27
        private const val DEVICE_TYPE_BLE_BROADCAST = 30
    }

    /**
     * Isolated so Dalvik on Android 4.4 never loads AudioDeviceInfo or the
     * API 28 getStreamVolumeDb() method.
     */
    private object Api28 {
        fun streamVolumeDb(manager: AudioManager, index: Int, deviceType: Int): Float =
            manager.getStreamVolumeDb(AudioManager.STREAM_MUSIC, index, deviceType)

        fun activeOutputDeviceType(manager: AudioManager): Int {
            val devices = try {
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            } catch (_: Throwable) {
                return DEVICE_TYPE_UNKNOWN
            }
            // External routes are listed alongside the built-in speaker, so
            // pick the currently likely active route first.
            val priority = intArrayOf(
                DEVICE_TYPE_BLUETOOTH_A2DP,
                DEVICE_TYPE_BLE_HEADSET,
                DEVICE_TYPE_BLE_SPEAKER,
                DEVICE_TYPE_BLE_BROADCAST,
                DEVICE_TYPE_BLUETOOTH_SCO,
                DEVICE_TYPE_USB_HEADSET,
                DEVICE_TYPE_USB_DEVICE,
                DEVICE_TYPE_USB_ACCESSORY,
                DEVICE_TYPE_WIRED_HEADSET,
                DEVICE_TYPE_WIRED_HEADPHONES,
                DEVICE_TYPE_BUILTIN_SPEAKER_SAFE,
                DEVICE_TYPE_BUILTIN_SPEAKER,
                DEVICE_TYPE_BUILTIN_EARPIECE,
                DEVICE_TYPE_TELEPHONY
            )
            for (wanted in priority) {
                for (device in devices) {
                    if (device.type == wanted) return wanted
                }
            }
            return DEVICE_TYPE_UNKNOWN
        }
    }

    private val levelLock = Any()
    private val latestLevels = FloatArray(BAND_COUNT)
    private val loudnessWeights = floatArrayOf(
        0.18f, 0.14f, 0.12f, 0.10f, 0.09f, 0.08f,
        0.07f, 0.06f, 0.05f, 0.04f, 0.04f, 0.03f
    )
    @Volatile
    private var visualizer: Visualizer? = null

    @Volatile
    var isAvailable: Boolean = false
        private set

    private val audioManager: AudioManager? = try {
        context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    } catch (_: Throwable) {
        null
    }

    // Loudness state. The measurement itself is polled from the render thread;
    // the normalized FFT fallback is published by the capture callback.
    private val measurement = Visualizer.MeasurementPeakRms()
    private var measurementModeReady = false
    @Volatile
    private var measurementSeenSignal = false
    @Volatile
    private var measuredLoudness = 0f
    private var lastLoudnessPollAtMillis = 0L
    private var lastVolumePollAtMillis = 0L
    private var lastDevicePollAtMillis = 0L
    private var cachedVolumeDb = 0f
    private var cachedOutputDeviceType = DEVICE_TYPE_UNKNOWN
    @Volatile
    private var spectralLoudness = 0f
    @Volatile
    private var spectralBass = 0f
    @Volatile
    private var captureStartedAtMillis = 0L

    /**
     * Some ROMs accept the Visualizer setup but never deliver FFT callbacks.
     * A timestamp lets [readInto] fall back to the procedural renderer instead
     * of feeding zeros forever (which would freeze the merged wave).
     */
    @Volatile
    private var lastFftAtMillis: Long = 0L

    /**
     * Timestamp of the last non-silent FFT frame. Some OEM implementations
     * deliver perfectly valid callbacks filled with zeros for the global mix;
     * requiring actual energy prevents those zeros from replacing the
     * procedural animation with a flat line.
     */
    @Volatile
    private var lastSignalAtMillis: Long = 0L

    /** Exponential peak follower for quiet tracks; only touched by the callback. */
    private var agcPeak = 0f

    private val captureListener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(
            visualizer: Visualizer?,
            waveform: ByteArray?,
            samplingRate: Int
        ) {
            // FFT only; no waveform or microphone samples are retained.
        }

        override fun onFftDataCapture(
            visualizer: Visualizer?,
            fft: ByteArray?,
            samplingRate: Int
        ) {
            if (fft == null || fft.size < 4) return
            if (!isAvailable) return
            val hasSignal = updateBands(
                fft,
                normalizeSampleRate(visualizer, samplingRate)
            )
            val now = SystemClock.elapsedRealtime()
            lastFftAtMillis = now
            if (hasSignal) lastSignalAtMillis = now
        }
    }

    /**
     * Starts the global-mix visualizer if the user granted the permission and
     * the device supports it. Does not prompt for permission itself.
     */
    @Synchronized
    fun start(): Boolean {
        val ctx = context ?: return false
        if (visualizer != null) return isAvailable
        if (!hasPermission(ctx, Manifest.permission.RECORD_AUDIO) ||
            !hasPermission(ctx, Manifest.permission.MODIFY_AUDIO_SETTINGS)
        ) {
            return false
        }

        var created: Visualizer? = null
        try {
            created = Visualizer(0)
            val range = Visualizer.getCaptureSizeRange()
            val minimum = range.getOrNull(0) ?: 1024
            val maximum = range.getOrNull(1) ?: 1024
            val captureSize = 1024.coerceIn(minimum, maximum)
            if (created.setCaptureSize(captureSize) != Visualizer.SUCCESS) {
                Log.w(TAG, "Visualizer rejected capture size $captureSize")
            }
            try {
                created.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            } catch (e: Exception) {
                Log.w(TAG, "Normalized scaling unavailable: ${e.message}")
            }
            val measurementSupported = try {
                created.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS) ==
                    Visualizer.SUCCESS
            } catch (e: Exception) {
                Log.w(TAG, "Peak/RMS measurement unavailable: ${e.message}")
                false
            }

            // getMaxCaptureRate() is in milliHertz. The visualizer only needs
            // ~8–10 updates per second; using the platform maximum doubles
            // the FFT work and audio-effect callbacks for no visible gain.
            val maxRate = Visualizer.getMaxCaptureRate().coerceAtLeast(10_000)
            val captureRate = (maxRate / 2)
                .coerceAtLeast(8_000)
                .coerceAtMost(maxRate)
            val result = created.setDataCaptureListener(
                captureListener,
                captureRate,
                false,
                true
            )
            if (result != Visualizer.SUCCESS) {
                throw IllegalStateException("Visualizer listener error $result")
            }
            val enableResult = created.setEnabled(true)
            if (enableResult != Visualizer.SUCCESS) {
                throw IllegalStateException("Visualizer enable error $enableResult")
            }

            visualizer = created
            resetLoudnessState()
            measurementModeReady = measurementSupported
            agcPeak = 0f
            lastFftAtMillis = 0L
            lastSignalAtMillis = 0L
            captureStartedAtMillis = SystemClock.elapsedRealtime()
            synchronized(levelLock) { latestLevels.fill(0f) }
            isAvailable = true
            return true
        } catch (e: Exception) {
            Log.w(TAG, "Real spectrum unavailable: ${e.message}")
            if (created != null) {
                try {
                    created.setEnabled(false)
                } catch (_: Exception) {
                    Unit
                }
                try {
                    created.release()
                } catch (_: Exception) {
                    Unit
                }
            }
            visualizer = null
            resetLoudnessState()
            isAvailable = false
            lastFftAtMillis = 0L
            lastSignalAtMillis = 0L
            synchronized(levelLock) { latestLevels.fill(0f) }
            return false
        }
    }

    @Synchronized
    fun stop() {
        val active = visualizer
        visualizer = null
        isAvailable = false
        resetLoudnessState()
        lastFftAtMillis = 0L
        lastSignalAtMillis = 0L
        if (active != null) {
            try {
                active.setDataCaptureListener(null, 0, false, false)
            } catch (_: Exception) {
                Unit
            }
            try {
                active.setEnabled(false)
            } catch (_: Exception) {
                Unit
            }
            try {
                active.release()
            } catch (_: Exception) {
                Unit
            }
        }
        synchronized(levelLock) { latestLevels.fill(0f) }
    }

    private fun resetLoudnessState() {
        measurementModeReady = false
        measurementSeenSignal = false
        measuredLoudness = 0f
        lastLoudnessPollAtMillis = 0L
        lastVolumePollAtMillis = 0L
        lastDevicePollAtMillis = 0L
        cachedVolumeDb = 0f
        cachedOutputDeviceType = DEVICE_TYPE_UNKNOWN
        spectralLoudness = 0f
        spectralBass = 0f
        captureStartedAtMillis = 0L
        measurement.mPeak = 0
        measurement.mRms = 0
    }

    /**
     * True only when the effect has delivered an FFT frame recently. The
     * renderer uses this to restart a dead Visualizer; [readInto] additionally
     * requires actual signal energy so zero-filled frames still fall back.
     */
    fun hasRecentFft(): Boolean {
        if (!isAvailable) return false
        val last = lastFftAtMillis
        return last != 0L &&
            SystemClock.elapsedRealtime() - last <= FFT_STALE_MILLIS
    }

    /**
     * Copies the latest 12 normalized levels. Returns false when real capture
     * is not active, which tells the renderer to use its procedural fallback.
     */
    fun readInto(destination: FloatArray): Boolean {
        if (!isAvailable || destination.isEmpty()) return false
        val now = SystemClock.elapsedRealtime()
        val lastFft = lastFftAtMillis
        val lastSignal = lastSignalAtMillis
        if (lastFft == 0L ||
            now - lastFft > FFT_STALE_MILLIS ||
            lastSignal == 0L ||
            now - lastSignal > SIGNAL_STALE_MILLIS
        ) {
            // The effect may be accepted by the framework but silently not
            // produce callbacks or only zero-filled global-mix frames. Let
            // the wave use its procedural fallback instead of freezing.
            return false
        }
        var peak = 0f
        synchronized(levelLock) {
            val count = min(destination.size, BAND_COUNT)
            for (i in 0 until count) {
                if (latestLevels[i] > peak) peak = latestLevels[i]
            }
            if (peak < MIN_OUTPUT_LEVEL) {
                // A zero-filled callback can arrive between real frames. Do
                // not trade a moving fallback for a frozen flat wave.
                return false
            }
            latestLevels.copyInto(destination, 0, 0, count)
            if (destination.size > count) {
                destination.fill(0f, count)
            }
        }
        return true
    }

    /**
     * Copies the current music loudness into [destination]:
     *  - index 0: overall loudness, 0 = silence / very quiet, 1 = full/loud;
     *  - index 1: normalized low-frequency (bass) energy, 0..1.
     *
     * Returns true whenever real capture is alive, including true silence
     * (both values are then zero). Returns false only when the Visualizer has
     * stopped delivering callbacks, so the renderer can use its synthetic
     * fallback. The media volume compensation is applied before mapping, so
     * changing the phone's volume does not change the reported track loudness.
     */
    fun readLoudnessInto(destination: FloatArray): Boolean {
        if (!isAvailable || destination.size < 2) return false
        val now = SystemClock.elapsedRealtime()
        val lastFft = lastFftAtMillis
        if (lastFft == 0L || now - lastFft > FFT_STALE_MILLIS) return false
        // Some OEM firmwares deliver valid but permanently zero-filled FFT and
        // measurement frames for the global mix. If neither source has ever
        // seen any signal after 2.5 s of active playback, report unavailable so
        // the renderer uses its volume-independent fallback instead of showing
        // an eternally empty arc. One real signal disables this guard, which
        // keeps later silence and drops genuinely near-empty.
        val everHadSignal = lastSignalAtMillis != 0L || measurementSeenSignal
        val startedAt = captureStartedAtMillis
        if (!everHadSignal && startedAt != 0L && now - startedAt > 2_500L) {
            return false
        }

        if (measurementModeReady &&
            (lastLoudnessPollAtMillis == 0L ||
                now - lastLoudnessPollAtMillis >= LOUDNESS_POLL_MILLIS)
        ) {
            lastLoudnessPollAtMillis = now
            pollMeasurementLoudness(now)
        }

        if (measurementModeReady && measurementSeenSignal) {
            destination[0] = measuredLoudness
        } else {
            destination[0] = spectralLoudness
        }
        destination[1] = spectralBass
        return true
    }

    private fun pollMeasurementLoudness(now: Long) {
        val active = visualizer ?: return
        val result = try {
            active.getMeasurementPeakRms(measurement)
        } catch (_: Throwable) {
            Visualizer.ERROR
        }
        if (result != Visualizer.SUCCESS) {
            measurementModeReady = false
            return
        }
        val rmsMb = measurement.mRms
        if (rmsMb <= MEASUREMENT_FLOOR_MB) {
            // The framework reports -9600 mB for a completely silent window.
            // Do not try to "compensate" that floor by the system volume.
            measuredLoudness = 0f
            return
        }
        measurementSeenSignal = true

        val volumeDb = currentVolumeDb(now)
        val trackDb = (rmsMb / 100f) - volumeDb
        if (trackDb <= LOUDNESS_GATE_DB) {
            measuredLoudness = 0f
            return
        }
        val linear = 10f.pow(trackDb / 20f) * LOUDNESS_RMS_GAIN
        val mapped = linear.coerceIn(0f, 1f)
        measuredLoudness = if (mapped < LOUDNESS_MIN_LEVEL) 0f else mapped
    }

    /**
     * Visualizer's RMS measurement sees the output mix after the media stream
     * volume has been applied. Subtracting [cachedVolumeDb] recovers the track
     * level as it was mastered / decoded, independent of the phone's volume
     * setting. API 28+ exposes the real device/volume-curve dB value; older
     * releases use the classic AOSP -58 dB..0 dB linear-in-dB curve.
     */
    private fun currentVolumeDb(now: Long): Float {
        val manager = audioManager ?: return 0f
        if (lastVolumePollAtMillis != 0L &&
            now - lastVolumePollAtMillis < VOLUME_POLL_MILLIS
        ) {
            return cachedVolumeDb
        }
        lastVolumePollAtMillis = now
        try {
            val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (maximum <= 0) {
                cachedVolumeDb = 0f
                return cachedVolumeDb
            }
            val fraction = (current.toFloat() / maximum.toFloat())
                .coerceIn(0f, 1f)
            var db = Float.NaN
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (lastDevicePollAtMillis == 0L ||
                    now - lastDevicePollAtMillis >= DEVICE_POLL_MILLIS
                ) {
                    lastDevicePollAtMillis = now
                    cachedOutputDeviceType = Api28.activeOutputDeviceType(manager)
                }
                db = try {
                    Api28.streamVolumeDb(manager, current, cachedOutputDeviceType)
                } catch (_: Throwable) {
                    Float.NaN
                }
                if (!db.isFinite()) {
                    db = try {
                        Api28.streamVolumeDb(manager, current, DEVICE_TYPE_UNKNOWN)
                    } catch (_: Throwable) {
                        Float.NaN
                    }
                }
            }
            if (!db.isFinite()) {
                db = -58f * (1f - fraction)
            }
            cachedVolumeDb = db.coerceIn(
                MIN_COMPENSATED_VOLUME_DB,
                MAX_COMPENSATED_VOLUME_DB
            )
        } catch (_: Throwable) {
            cachedVolumeDb = cachedVolumeDb.coerceIn(
                MIN_COMPENSATED_VOLUME_DB,
                MAX_COMPENSATED_VOLUME_DB
            )
        }
        return cachedVolumeDb
    }

    private fun updateBands(fft: ByteArray, sampleRate: Int): Boolean {
        val n = fft.size
        if (sampleRate <= 0 || n < 4) return false
        val bins = n / 2 + 1
        val levels = FloatArray(BAND_COUNT)
        var maximum = 0f

        for (band in 0 until BAND_COUNT) {
            val startFraction = band / BAND_COUNT.toFloat()
            val endFraction = (band + 1) / BAND_COUNT.toFloat()
            val startHz = hzAt(startFraction)
            val endHz = hzAt(endFraction)
            var lowBin = ceil(startHz * n / sampleRate).toInt()
                .coerceIn(1, bins - 1)
            var highBin = floor(endHz * n / sampleRate).toInt()
                .coerceIn(lowBin, bins - 1)
            if (highBin < lowBin) highBin = lowBin

            var sumSquares = 0f
            var peak = 0f
            var count = 0
            for (bin in lowBin..highBin) {
                val magnitude = magnitudeAt(fft, bin, n) / FFT_COMPONENT_SCALE
                val value = magnitude.coerceIn(0f, 1f)
                sumSquares += value * value
                if (value > peak) peak = value
                count++
            }
            if (count == 0) continue
            val rms = sqrt(sumSquares / count)
            // A narrow tone should remain visible instead of disappearing in
            // an average over many high-frequency bins.
            val raw = (rms * 0.62f + peak * 0.38f)
            val shaped = ((raw - NOISE_FLOOR) / (1f - NOISE_FLOOR))
                .coerceIn(0f, 1f)
                .pow(OUTPUT_GAMMA)
            levels[band] = shaped
            if (shaped > maximum) maximum = shaped
        }

        // Normalized, AGC-free spectrum loudness used as a volume-independent
        // fallback before the first RMS measurement arrives (and on devices
        // whose Visualizer lacks measurement support).
        var weighted = 0f
        for (band in 0 until BAND_COUNT) {
            weighted += levels[band] * loudnessWeights[band]
        }
        val bass = ((levels[0] + levels[1] + levels[2]) / 3f * 1.18f)
            .coerceIn(0f, 1f)

        // A gentle automatic gain makes quiet albums visible without letting
        // an idle noise floor paint the whole spectrum. The renderer applies
        // its own attack/decay smoothing afterwards.
        if (maximum < MIN_SIGNAL_LEVEL) {
            agcPeak *= 0.90f
            spectralLoudness = 0f
            spectralBass = 0f
            synchronized(levelLock) { latestLevels.fill(0f) }
            return false
        }
        spectralLoudness = (weighted * 1.55f).coerceIn(0f, 1f)
        spectralBass = bass
        agcPeak = max(maximum, agcPeak * 0.94f)
        val reference = max(agcPeak, MIN_AGC_REFERENCE)
        synchronized(levelLock) {
            for (band in 0 until BAND_COUNT) {
                latestLevels[band] = (levels[band] / reference)
                    .coerceIn(0f, 1f)
                    .pow(0.88f)
            }
        }
        return true
    }

    private fun magnitudeAt(fft: ByteArray, bin: Int, n: Int): Float {
        if (bin == 0) return abs(fft[0].toInt()).toFloat()
        if (bin == n / 2) return abs(fft[1].toInt()).toFloat()
        val index = bin * 2
        if (index + 1 >= fft.size) return 0f
        return hypot(fft[index].toFloat(), fft[index + 1].toFloat())
    }

    private fun hzAt(fraction: Float): Float {
        val ratio = MAX_HZ / MIN_HZ
        return MIN_HZ * ratio.pow(fraction.coerceIn(0f, 1f))
    }

    /**
     * Callback implementations differ between releases/OEMs: some report Hz,
     * some report milliHertz, and a few report 0 until the first capture.
     */
    private fun normalizeSampleRate(visualizer: Visualizer?, callbackRate: Int): Int {
        val candidate = when {
            callbackRate > 0 -> callbackRate
            else -> try {
                visualizer?.samplingRate ?: 0
            } catch (_: Exception) {
                0
            }
        }
        return when {
            candidate <= 0 -> 44_100
            candidate > 1_000_000 -> candidate / 1000
            candidate < 8_000 -> candidate * 1000
            else -> candidate
        }
    }

    private fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
}
