package de.steppicrew.kladde.diary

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
}
