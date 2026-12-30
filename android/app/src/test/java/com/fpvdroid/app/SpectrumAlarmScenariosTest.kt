package com.fpvdroid.app

import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Spectrum tab's alarm in the app, against the fake native side: the radio looks, rests and is given back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = AppHarness.PHONE, shadows = [RecordingUsbManager::class])
class SpectrumAlarmScenariosTest : AppHarness() {
    private fun alarmOn() {
        saveChannel(5760, 'F')
        plug(adapter(), broadcast = false)
        launch()
        advance(300)
        showTab(R.string.tab_spectrum)
        advance(300)
        fake.clearCalls()
        click(pill(R.string.alarm))
        assertEquals(1, fake.count("sweep"))   // a look from its first pass
        assertEquals("sweep", fake.mode)
    }

    private fun lookOver() {
        fake.sweeps = SpectrumAlarm.PASSES
        advance(500)
    }

    private fun sounded() = fake.calls("log").count { it.args[0].toString().startsWith("spectrum alarm:") }

    @Test
    fun itLooksRestsAndLooksAgainAndSoundsForAStrongSignal() {
        alarmOn()
        advance(2000)
        assertEquals("sweep", fake.mode)
        lookOver()
        assertEquals("idle", fake.mode)
        assertEquals(0, sounded())

        fake.carriers += Carrier(5769.2, 12.0, 31f)   // R4
        advance(8500)
        assertEquals(2, fake.count("sweep"))
        assertEquals("sweep", fake.mode)
        lookOver()
        assertEquals("idle", fake.mode)
        assertEquals(1, sounded())
        assertEquals("Signal", headline)
        assertTrue(detail, "R4 · 31 dB" in detail)
    }

    /** The user's own router on R1's frequency, not recognised as Wi-Fi: no alarm until there is video there. */
    @Test
    fun aRouterIsLetBeAndVideoOnItsFrequencyIsNot() {
        fake.carriers += Carrier(5660.0, 17.0, 35f)
        fake.videos = emptyList()
        alarmOn()
        assertEquals("video", fake.last("sweep")!!.args.last())
        lookOver()
        assertEquals("idle", fake.mode)
        assertEquals(0, sounded())

        fake.videos = listOf(Carrier(5658.3, 14.0, 28f))
        advance(10_000)
        assertEquals("sweep", fake.mode)
        lookOver()
        assertEquals(1, sounded())
        assertTrue(detail, "R1 · 28 dB" in detail)
    }

    @Test
    fun aSignalUnderTheLevelIsLetBe() {
        Settings(app).alarmDb = 35
        fake.carriers += Carrier(5769.2, 12.0, 31f)
        alarmOn()
        lookOver()
        assertEquals("idle", fake.mode)
        assertEquals(0, sounded())
    }

    @Test
    fun turnedOffTheTabSweepsAsBefore() {
        alarmOn()
        lookOver()
        assertFalse(pill(R.string.sweep).visibility == View.VISIBLE)
        click(pill(R.string.alarm_stop))
        assertEquals("sweep", fake.mode)
        fake.sweeps = 9
        advance(12_000)
        assertEquals("sweep", fake.mode)
        assertEquals(2, fake.count("sweep"))
    }

    @Test
    fun leavingTheTabWhileItRestsWatchesTheChannelAgain() {
        alarmOn()
        lookOver()
        assertEquals("idle", fake.mode)
        showTab(R.string.tab_channel)
        assertEquals("watch", fake.mode)
        advance(12_000)
        assertEquals(1, fake.count("sweep"))
        assertEquals("watch", fake.mode)
    }

    @Test
    fun backFromTheBackgroundItGoesOn() {
        alarmOn()
        lookOver()
        controller.pause().stop()
        advance(12_000)
        assertEquals(1, fake.count("sweep"))
        controller.start().resume()
        advance(300)
        assertEquals("sweep", fake.mode)
        lookOver()
        assertEquals("idle", fake.mode)
    }
}
