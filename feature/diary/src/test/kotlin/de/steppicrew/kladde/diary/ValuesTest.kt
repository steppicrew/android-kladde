package de.steppicrew.kladde.diary

import de.steppicrew.kladde.model.WEATHER_SKIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
        assertEquals("3", formatNumber(3.0))
        assertEquals("2.5", formatNumber(2.5))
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
