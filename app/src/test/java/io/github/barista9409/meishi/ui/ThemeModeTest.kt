package io.github.barista9409.meishi.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {
    @Test fun modes() {
        assertEquals(listOf(true, false), listOf(true, false).map { ThemeMode.SYSTEM.isDark(it) })
        assertEquals(listOf(false, false), listOf(true, false).map { ThemeMode.LIGHT.isDark(it) })
        assertEquals(listOf(true, true), listOf(true, false).map { ThemeMode.DARK.isDark(it) })
        assertEquals(ThemeMode.SYSTEM, ThemeMode.of("")); assertEquals(ThemeMode.DARK, ThemeMode.of("DARK"))
    }
}
