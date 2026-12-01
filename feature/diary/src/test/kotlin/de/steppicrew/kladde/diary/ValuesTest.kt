package de.steppicrew.kladde.diary

import de.steppicrew.kladde.model.WEATHER_SKIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class ValuesTest {
    @Test
    fun `numbers are read with a comma or a point, anything else is none`() {
        assertEquals(2.5, parseNumber(" 2,5 "))
        assertEquals(3.0, parseNumber("3"))
        assertNull(parseNumber("drei"))
        assertNull(parseNumber(""))
        assertNull(parseNumber("NaN"))
    }

    @Test
    fun `whole numbers are shown without a fraction`() {
        assertEquals("3", formatNumber(3.0, Locale.GERMAN))
        assertEquals("2,5", formatNumber(2.5, Locale.GERMAN))
        assertEquals("2.5", formatNumber(2.5, Locale.ENGLISH))
        assertEquals("1234,57", formatNumber(1234.567, Locale.GERMAN))
    }

    @Test
    fun `hours are shown as h mm and read as h mm or as a number`() {
        assertEquals("7:30", formatHours(7.5))
        assertEquals("7:40", formatHours(460 / 60.0))
        assertEquals("0:05", formatHours(5 / 60.0))
        assertEquals(7.5, parseHours("7:30"))
        assertEquals(7.5, parseHours(" 7,5 "))
        assertEquals(8.0, parseHours("8"))
        assertNull(parseHours("7:75"))
        assertNull(parseHours("viel"))
    }

    @Test
    fun `the weather goes from worst to best`() {
        assertEquals(5, WEATHER.size)
        assertEquals("☀️", WEATHER.last())
    }

    @Test
    fun `each kind of sky has a symbol, an unknown code shows as it is`() {
        assertEquals(WEATHER_SKIES.size, SKY_SYMBOLS.size)
        assertEquals("🌧️", skySymbol("rain"))
        assertEquals("hail", skySymbol("hail"))
    }
}
