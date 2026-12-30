package io.github.barista9409.meishi.ui

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Light = lightColorScheme(primary = Color(0xFF1F5C8B), secondary = Color(0xFF52606D), tertiary = Color(0xFFB4552D))
private val Dark = darkColorScheme(primary = Color(0xFF9CCAF2), secondary = Color(0xFFBAC7D4), tertiary = Color(0xFFFFB59A))

/** 画面の明るさ（設定の「画面のデザイン」で選ぶ） */
enum class ThemeMode(val title: String) {
    SYSTEM("システムに合わせる"), LIGHT("ライト"), DARK("ダーク");

    fun isDark(system: Boolean) = when (this) { SYSTEM -> system; LIGHT -> false; DARK -> true }

    companion object {
        /** 今の選び方（変えるとすぐ全部の画面に効く） */
        var current by mutableStateOf(SYSTEM)
        fun of(name: String) = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

@Composable
fun MeishiTheme(content: @Composable () -> Unit) {
    val dark = ThemeMode.current.isDark(isSystemInDarkTheme())
    val ctx = LocalContext.current
    // 上下のバーの字の色も合わせる（帯の色は enableEdgeToEdge の最初の値と同じ）
    LaunchedEffect(dark) {
        (ctx as? ComponentActivity)?.enableEdgeToEdge(
            SystemBarStyle.auto(0, 0) { dark },
            SystemBarStyle.auto(0xE6FFFFFF.toInt(), 0x801B1B1B.toInt()) { dark },
        )
    }
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
