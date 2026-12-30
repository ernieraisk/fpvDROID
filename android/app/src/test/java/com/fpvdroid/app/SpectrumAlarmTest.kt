package com.fpvdroid.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Spectrum tab's alarm by itself ([SpectrumAlarm]): when it looks, and what it sounds for. */
class SpectrumAlarmTest {
    private val alarm = SpectrumAlarm()

    private fun seen(vararg carriers: Carrier, passes: Int = SpectrumAlarm.PASSES) =
        Spectrum(5635.0, 0.5, FloatArray(4), carriers.toList(), sweeps = passes)

    @Test
    fun offItWantsNothing() {
        alarm.sweepStarted(1000)
        assertFalse(alarm.due(1_000_000))
        assertFalse(alarm.judge(seen(Carrier(5769.0, 12.0, 40f)), 15))
        assertNull(alarm.over)
    }

    @Test
    fun itLooksEveryTenSecondsFromStartToStart() {
        alarm.begin()
        assertTrue(alarm.due(50_000))   // the first at once
        alarm.sweepStarted(50_000)
        assertFalse(alarm.due(50_000))
        assertNull(alarm.nextInS(52_000))
        assertTrue(alarm.judge(seen(), 15))
        assertEquals(6, alarm.nextInS(54_000))
        assertFalse(alarm.due(59_999))
        assertTrue(alarm.due(60_000))
    }

    @Test
    fun aSlowLookIsLetFinish() {
        alarm.begin()
        alarm.sweepStarted(0)
        assertFalse(alarm.due(15_000))
        assertFalse(alarm.judge(seen(Carrier(5769.0, 12.0, 40f), passes = SpectrumAlarm.PASSES - 1), 15))
        assertTrue(alarm.judge(seen(), 15))
        assertTrue(alarm.due(15_000))
    }

    @Test
    fun itSoundsForTheStrongestSignalAtTheLevelOrOverButNotForWifi() {
        fun over(vararg carriers: Carrier): Double? {
            alarm.begin()
            alarm.sweepStarted(0)
            assertTrue(alarm.judge(seen(*carriers), 15))
            return alarm.over?.mhz
        }
        assertNull(over(Carrier(5769.0, 12.0, 14.9f)))
        assertEquals(5769.0, over(Carrier(5769.0, 12.0, 15f))!!, 0.0)
        assertEquals(5806.0, over(Carrier(5769.0, 12.0, 20f), Carrier(5806.0, 12.0, 30f))!!, 0.0)
        assertNull(over(Carrier(5745.0, 18.0, 40f, SignalKind.WIFI)))
        assertEquals(5735.0, over(Carrier(5745.0, 18.0, 40f, SignalKind.WIFI), Carrier(5735.0, 19.0, 18f, SignalKind.DJI))!!, 0.0)
    }

    /** The radio has checked for analog video: only that counts, and on a Wi-Fi network's frequency too. */
    @Test
    fun whereTheRadioChecksOnlyVideoCounts() {
        val net = Signal(5650.0, 5670.0, SignalKind.WIFI, "Wi-Fi 132")
        fun over(carriers: List<Carrier>, videos: List<Carrier>, signals: List<Signal> = emptyList()): Double? {
            alarm.begin()
            alarm.sweepStarted(0)
            assertTrue(alarm.judge(Spectrum(5635.0, 0.5, FloatArray(4), carriers, sweeps = SpectrumAlarm.PASSES,
                signals = signals, videos = videos), 15))
            return alarm.over?.mhz
        }
        val router = Carrier(5660.0, 17.0, 35f)   // not recognised yet
        assertNull(over(listOf(router), emptyList()))
        assertNull(over(listOf(router.copy(kind = SignalKind.DIGITAL)), emptyList(), listOf(net)))
        val r1 = Carrier(5658.3, 14.0, 28f)
        assertEquals(5658.3, over(listOf(router.copy(kind = SignalKind.WIFI)), listOf(r1), listOf(net))!!, 0.0)
        assertNull(over(listOf(router), listOf(r1.copy(snrDb = 14f))))
        assertEquals(5735.0, over(listOf(router, Carrier(5735.0, 19.0, 18f, SignalKind.DJI)), emptyList())!!, 0.0)
    }

    @Test
    fun theSignalIsForgottenWhenItIsGoneOrTheAlarmIsOff() {
        alarm.begin()
        alarm.sweepStarted(0)
        alarm.judge(seen(Carrier(5769.0, 12.0, 30f)), 15)
        alarm.sweepStarted(10_000)
        assertEquals(5769.0, alarm.over!!.mhz, 0.0)   // it stands until the next look is over
        alarm.judge(seen(), 15)
        assertNull(alarm.over)

        alarm.sweepStarted(20_000)
        alarm.judge(seen(Carrier(5769.0, 12.0, 30f)), 15)
        alarm.end()
        assertNull(alarm.over)
        assertFalse(alarm.due(1_000_000))
    }
}
