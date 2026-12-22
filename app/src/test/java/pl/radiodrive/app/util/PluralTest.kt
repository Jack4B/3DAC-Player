package pl.radiodrive.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class PluralTest {
    @Test
    fun polishForms() {
        fun f(n: Int) = plural(n, "utwór", "utwory", "utworów")
        assertEquals("0 utworów", f(0))
        assertEquals("1 utwór", f(1))
        assertEquals("3 utwory", f(3))
        assertEquals("5 utworów", f(5))
        assertEquals("12 utworów", f(12))
        assertEquals("21 utworów", f(21))
        assertEquals("22 utwory", f(22))
        assertEquals("112 utworów", f(112))
    }
}
