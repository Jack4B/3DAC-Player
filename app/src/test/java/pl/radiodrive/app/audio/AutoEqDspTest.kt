package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.AutoEq
import pl.radiodrive.app.data.ParametricEq
import pl.radiodrive.app.data.PeqFilter
import pl.radiodrive.app.data.PeqType
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class AutoEqDspTest {

    private val sample = """
        Preamp: -6.2 dB
        Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
        Filter 2: ON PK Fc 2180 Hz Gain -3.1 dB Q 1.41
        Filter 3: OFF PK Fc 3000 Hz Gain 9.0 dB Q 2.00
        Filter 4: ON PK Fc 6150,5 Hz Gain 4,2 dB Q 3.2
        Filter 5: ON HSC Fc 10000 Hz Gain -2.0 dB Q 0.70
        Filter 6: ON LP Fc 18000 Hz
    """.trimIndent()

    @Test
    fun parsesAutoEqParametricFile() {
        val r = AutoEq.parse(sample, "Sony WH-1000XM4") as AutoEq.ParseResult.Ok
        assertEquals(-6.2, r.eq.preampDb, 1e-9)
        assertEquals(4, r.eq.filters.size)
        assertEquals(1, r.skipped) // LP is not supported, OFF lines are ignored silently
        assertEquals(PeqFilter(PeqType.LOW_SHELF, 105.0, 5.5, 0.70), r.eq.filters[0])
        assertEquals(PeqFilter(PeqType.PEAK, 6150.5, 4.2, 3.2), r.eq.filters[2])
        assertEquals(PeqType.HIGH_SHELF, r.eq.filters[3].type)
    }

    @Test
    fun rejectsUnrelatedFilesAndRoundTripsStorage() {
        assertTrue(AutoEq.parse("hello world", "x") is AutoEq.ParseResult.Error)
        val eq = (AutoEq.parse(sample, "Sony") as AutoEq.ParseResult.Ok).eq
        assertEquals(eq, AutoEq.decode(AutoEq.encode(eq)))
        assertEquals(null, AutoEq.decode("nonsense"))
        assertEquals("Sony WH-1000XM4", AutoEq.nameFromFile("Sony WH-1000XM4 ParametricEQ.txt"))
        assertEquals("WH-1000XM4", AutoEq.deviceLabel("BT:WH-1000XM4"))
    }

    private fun gainDbAt(freq: Double, eq: ParametricEq, amplitude: Double = 0.1): Double {
        val sr = 48_000
        val core = SonoraAudiophileDspCore()
        core.configureSampleRate(sr)
        core.updateConfig(AudiophileDspConfig(parametricEq = eq, autoHeadroomEnabled = true, truePeakLimiterEnabled = false))
        val frames = sr / 2
        val buf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val s = amplitude * sin(2.0 * PI * freq * f / sr)
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
        core.processStereoFrames(buf, frames)
        // Measure the settled second half only.
        val tail = (frames / 2 until frames).map { buf[it * 2] }
        val rms = sqrt(tail.map { it * it }.average())
        return 20 * log10(rms / (amplitude / sqrt(2.0)))
    }

    @Test
    fun peakFilterAndPreampShapeTheResponse() {
        val eq = ParametricEq("t", -6.0, listOf(PeqFilter(PeqType.PEAK, 1000.0, 6.0, 1.0)))
        assertEquals(0.0, gainDbAt(1000.0, eq), 0.3)
        assertEquals(-6.0, gainDbAt(100.0, eq), 0.3)
    }

    @Test
    fun shelvesFollowTheirSide() {
        val low = ParametricEq("t", 0.0, listOf(PeqFilter(PeqType.LOW_SHELF, 105.0, 6.0, 0.7)))
        assertEquals(6.0, gainDbAt(25.0, low), 0.5)
        assertEquals(0.0, gainDbAt(5000.0, low), 0.3)
        val high = ParametricEq("t", 0.0, listOf(PeqFilter(PeqType.HIGH_SHELF, 4000.0, -6.0, 0.7)))
        assertEquals(-6.0, gainDbAt(16000.0, high), 0.5)
        assertEquals(0.0, gainDbAt(200.0, high), 0.3)
    }

    @Test
    fun parametricEqActivatesTheProcessorOnlyWhenEffective() {
        assertFalse(AudiophileDspConfig().hasAnyActiveProcessing())
        assertTrue(AudiophileDspConfig(parametricEq = ParametricEq("t", -3.0, emptyList())).hasAnyActiveProcessing())
        assertFalse(AudiophileDspConfig(parametricEq = ParametricEq("t", 0.0, emptyList())).hasAnyActiveProcessing())
    }
}
