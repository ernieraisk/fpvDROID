package com.fpvdroid.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** What the Spectrum tab says of its alarm while it is on. */
data class SpectrumAlarmState(
    /** Seconds until the next look; null: the radio is looking now. */
    val nextInS: Int? = null,
    /** The strongest signal the last look found over the level ("R4 · 31 dB"); null: none. */
    val over: String? = null,
)

/**
 * The Spectrum tab's alarm, as its timing and its judgement alone: every [EVERY_MS] the radio looks at the band for
 * [PASSES] passes and then rests until the next look, and a look that finds a signal as strong as the level set is one to
 * sound the alarm for. [MainActivity] does what it says to the radio.
 *
 * Two passes, not one: the second has its steps half a step off the first's, and so fills in the few MHz in the middle
 * of each step that the first leaves out (native/radio/sweep.h), where something seen before could still stand.
 */
internal class SpectrumAlarm {
    var on = false
        private set
    /** The look under way has not been judged yet. */
    var looking = false
        private set
    /** The strongest signal the last look found over the level. */
    var over: Carrier? = null
        private set
    private var startedAt: Long? = null   // when the last look began; null: none yet

    /** On, or on afresh (another band): the first look is due at once. */
    fun begin() {
        end()
        on = true
    }

    fun end() {
        on = false
        looking = false
        over = null
        startedAt = null
    }

    /** The radio has begun a sweep: with the alarm on, that is a look. */
    fun sweepStarted(now: Long) {
        if (!on) return
        looking = true
        startedAt = now
    }

    /** Time for the next look. A look that takes longer than [EVERY_MS] is let finish. */
    fun due(now: Long): Boolean = on && !looking && msLeft(now) <= 0

    /**
     * What the radio has seen so far of the look under way: true once it is over, with [over] then what it found that is
     * [levelDb] over the noise or more. Only video counts ([video]).
     */
    fun judge(seen: Spectrum?, levelDb: Int): Boolean {
        if (!looking || seen == null || seen.sweeps < PASSES) return false
        looking = false
        over = video(seen).filter { it.snrDb >= levelDb }.maxByOrNull { it.snrDb }
        return true
    }

    /**
     * What is video in [seen]: the digital systems the radio recognised, and the analog video it has made sure of by its
     * lines, on a Wi-Fi network's frequency too. Where it could not check (on USB 2), whatever it has not recognised as
     * something else stands in for the analog. A plain "digital" signal on a Wi-Fi network is taken for the network.
     */
    private fun video(seen: Spectrum): List<Carrier> {
        val wifi = seen.signals.filter { it.kind == SignalKind.WIFI }
        val digital = seen.carriers.filter { c ->
            c.kind != null && c.kind != SignalKind.WIFI &&
                !(c.kind == SignalKind.DIGITAL && wifi.any { c.mhz > it.loMhz && c.mhz < it.hiMhz })
        }
        return digital + (seen.videos ?: seen.carriers.filter { it.kind == null })
    }

    /** Whole seconds until the next look; null while one is under way. */
    fun nextInS(now: Long): Int? = if (looking) null else ((msLeft(now).coerceAtLeast(0) + 999) / 1000).toInt()

    private fun msLeft(now: Long): Long = startedAt?.let { it + EVERY_MS - now } ?: 0

    companion object {
        /** From the start of one look to the start of the next. */
        const val EVERY_MS = 10_000L
        /** A pass takes about two seconds. */
        const val PASSES = 2
    }
}

/** The alarm itself: three beeps at the phone's alarm volume (heard in silent mode too), and a vibration. */
internal class AlarmSounder(private val ctx: Context, private val ui: Handler, private val log: (String) -> Unit) {
    private var tone: ToneGenerator? = null
    private val quiet = Runnable { close() }

    @SuppressLint("MissingPermission")   // VIBRATE is in the manifest
    fun sound() {
        ui.removeCallbacks(quiet)
        close()
        try {
            tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME).also {
                it.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, SOUND_MS)
            }
        } catch (e: RuntimeException) {   // the phone has no audio track to spare
            log("spectrum alarm: no sound ($e)")
        }
        ui.postDelayed(quiet, SOUND_MS + 200L)
        val vibrator = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
            else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
        if (vibrator?.hasVibrator() != true) return
        // (as an alarm: that is let through where a vibration of no stated kind may not be)
        @Suppress("DEPRECATION")
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300, 150, 300), -1),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
    }

    /** Silent at once. */
    fun close() {
        tone?.release()
        tone = null
    }

    private companion object {
        const val SOUND_MS = 1000
    }
}
