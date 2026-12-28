package com.zetro.highchess.core

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Динамическая палитра приложения. Значения читаются из состояния Compose,
 * поэтому смена темы (тёмная / светлая / AMOLED / системная), шрифта или
 * переопределений от плагинов сразу перерисовывает интерфейс.
 */
object HighChessColors {
    private var darkTheme by mutableStateOf(true)
    private var amoledTheme by mutableStateOf(false)
    private var overrideColors by mutableStateOf<Map<String, String>>(emptyMap())
    private var fontKey by mutableStateOf("sans")

    fun apply(dark: Boolean, amoled: Boolean, overrides: Map<String, String>, font: String = "sans") {
        darkTheme = dark
        amoledTheme = amoled
        overrideColors = overrides
        fontKey = font
    }

    fun reset() = apply(true, false, emptyMap(), "sans")

    val isDark: Boolean get() = darkTheme

    val fontFamily: FontFamily
        get() = when (fontKey.lowercase()) {
            "serif" -> FontFamily.Serif
            "mono", "monospace" -> FontFamily.Monospace
            "cursive" -> FontFamily.Cursive
            else -> FontFamily.SansSerif
        }

    private fun c(key: String, dark: Color, light: Color, amoled: Color? = null): Color {
        val base = if (darkTheme) (if (amoledTheme && amoled != null) amoled else dark) else light
        return parseHex(overrideColors[key], base)
    }

    val Background: Color get() = c("background", Color(0xFF161512), Color(0xFFF5F1EA), Color(0xFF000000))
    val Surface: Color get() = c("surface", Color(0xFF262421), Color(0xFFFFFFFF), Color(0xFF111110))
    val SurfaceHigh: Color get() = c("surfaceHigh", Color(0xFF322F2B), Color(0xFFEAE3D7), Color(0xFF1E1C1A))
    val Primary: Color get() = c("primary", Color(0xFFE6915C), Color(0xFFC2652A), Color(0xFFE6915C))
    val Brown: Color get() = c("brown", Color(0xFF9A6A43), Color(0xFFB07A4C), Color(0xFF8F6340))
    val BrownDark: Color get() = c("brownDark", Color(0xFF6B4A2F), Color(0xFF7C593A), Color(0xFF5E4229))
    val OnPrimary: Color get() = c("onPrimary", Color(0xFF1E1209), Color(0xFFFFFFFF), Color(0xFF1E1209))
    val Text: Color get() = c("text", Color(0xFFF2EFE9), Color(0xFF211C17), Color(0xFFF2EFE9))
    val Muted: Color get() = c("muted", Color(0xFFB3AAA0), Color(0xFF6E645A), Color(0xFFA9A199))
    val Error: Color get() = c("error", Color(0xFFE06C6C), Color(0xFFC0392B), Color(0xFFE06C6C))
    val Success: Color get() = c("success", Color(0xFF7CB56A), Color(0xFF3F8F44), Color(0xFF7CB56A))
}

data class BoardPalette(
    val light: Color,
    val dark: Color,
    val lastMove: Color,
    val selected: Color,
    val legalDot: Color,
    val check: Color,
    val lightPiece: Color,
    val darkPiece: Color,
    val pieceOutline: Color,
    val coordOnLight: Color,
    val coordOnDark: Color,
)

fun parseHex(value: String?, fallback: Color): Color {
    if (value.isNullOrBlank()) return fallback
    val v = value.trim().removePrefix("#")
    return try {
        when (v.length) {
            6 -> Color(0xFF000000 or v.toLong(16))
            8 -> Color(v.toLong(16))
            else -> fallback
        }
    } catch (e: Exception) {
        fallback
    }
}

/** Доступные темы доски. */
val BOARD_THEME_KEYS = listOf("brown", "green", "blue", "gray", "walnut", "olive")

fun boardPalette(theme: String, overrides: Map<String, String>): BoardPalette {
    val base = when (theme) {
        "green" -> BoardPalette(
            light = Color(0xFFEEEED2), dark = Color(0xFF769656), lastMove = Color(0x99F7F769),
            selected = Color(0x88F7F769), legalDot = Color(0x661B1B1B), check = Color(0xAAE04A4A),
            lightPiece = Color(0xFFFFFFFF), darkPiece = Color(0xFF1A1A1A), pieceOutline = Color(0xFF1D1D1D),
            coordOnLight = Color(0xFF4E6B38), coordOnDark = Color(0xFFEEEED2),
        )
        "blue" -> BoardPalette(
            light = Color(0xFFDEE3E6), dark = Color(0xFF5D7B97), lastMove = Color(0x99F7F26C),
            selected = Color(0x88F7F26C), legalDot = Color(0x6614171A), check = Color(0xAAE04A4A),
            lightPiece = Color(0xFFFFFFFF), darkPiece = Color(0xFF14171A), pieceOutline = Color(0xFF14171A),
            coordOnLight = Color(0xFF48657F), coordOnDark = Color(0xFFE7ECEF),
        )
        "gray" -> BoardPalette(
            light = Color(0xFFD8D8D8), dark = Color(0xFF7E7E7E), lastMove = Color(0x99F2E36B),
            selected = Color(0x88F2E36B), legalDot = Color(0x66121212), check = Color(0xAAE04A4A),
            lightPiece = Color(0xFFFFFFFF), darkPiece = Color(0xFF161616), pieceOutline = Color(0xFF161616),
            coordOnLight = Color(0xFF5A5A5A), coordOnDark = Color(0xFFE5E5E5),
        )
        "walnut" -> BoardPalette(
            light = Color(0xFFE8D3B4), dark = Color(0xFF8B5A3C), lastMove = Color(0x99F2C14E),
            selected = Color(0x88F2C14E), legalDot = Color(0x661F140C), check = Color(0xAAE04A4A),
            lightPiece = Color(0xFFFFFBF2), darkPiece = Color(0xFF231710), pieceOutline = Color(0xFF231710),
            coordOnLight = Color(0xFF8B5A3C), coordOnDark = Color(0xFFE8D3B4),
        )
        "olive" -> BoardPalette(
            light = Color(0xFFE3E2C4), dark = Color(0xFF8A8A5C), lastMove = Color(0x99F6E05E),
            selected = Color(0x88F6E05E), legalDot = Color(0x661C1C10), check = Color(0xAAE04A4A),
            lightPiece = Color(0xFFFFFFFF), darkPiece = Color(0xFF1B1B12), pieceOutline = Color(0xFF1B1B12),
            coordOnLight = Color(0xFF6A6A44), coordOnDark = Color(0xFFE3E2C4),
        )
        else -> BoardPalette(
            light = Color(0xFFF0D9B5), dark = Color(0xFFB58863), lastMove = Color(0x99F6E05E),
            selected = Color(0x88F6E05E), legalDot = Color(0x661F1A14), check = Color(0xAAE04A4A),
            lightPiece = Color(0xFFFFFFFF), darkPiece = Color(0xFF1A1612), pieceOutline = Color(0xFF1A1612),
            coordOnLight = Color(0xFF8A6A47), coordOnDark = Color(0xFFF0D9B5),
        )
    }
    return base.copy(
        light = parseHex(overrides["boardLight"], base.light),
        dark = parseHex(overrides["boardDark"], base.dark),
        lastMove = parseHex(overrides["highlight"], base.lastMove),
        selected = parseHex(overrides["selected"], base.selected),
        legalDot = parseHex(overrides["legalDot"], base.legalDot),
        check = parseHex(overrides["check"], base.check),
        lightPiece = parseHex(overrides["lightPiece"], base.lightPiece),
        darkPiece = parseHex(overrides["darkPiece"], base.darkPiece),
    )
}

val LocalBoardPalette = androidx.compose.runtime.staticCompositionLocalOf { boardPalette("brown", emptyMap()) }

@Composable
fun HighChessTheme(overrides: Map<String, String>, content: @Composable () -> Unit) {
    val dark = HighChessColors.isDark
    val scheme = if (dark) {
        darkColorScheme(
            primary = HighChessColors.Primary,
            onPrimary = HighChessColors.OnPrimary,
            secondary = HighChessColors.Brown,
            onSecondary = HighChessColors.Text,
            background = HighChessColors.Background,
            onBackground = HighChessColors.Text,
            surface = HighChessColors.Surface,
            onSurface = HighChessColors.Text,
            surfaceVariant = HighChessColors.SurfaceHigh,
            onSurfaceVariant = HighChessColors.Muted,
            error = HighChessColors.Error,
        )
    } else {
        lightColorScheme(
            primary = HighChessColors.Primary,
            onPrimary = HighChessColors.OnPrimary,
            secondary = HighChessColors.Brown,
            onSecondary = HighChessColors.Text,
            background = HighChessColors.Background,
            onBackground = HighChessColors.Text,
            surface = HighChessColors.Surface,
            onSurface = HighChessColors.Text,
            surfaceVariant = HighChessColors.SurfaceHigh,
            onSurfaceVariant = HighChessColors.Muted,
            error = HighChessColors.Error,
        )
    }
    val ff = HighChessColors.fontFamily
    val typography = Typography(
        headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = HighChessColors.Text, fontFamily = ff),
        titleLarge = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Medium, color = HighChessColors.Text, fontFamily = ff),
        titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = HighChessColors.Text, fontFamily = ff),
        bodyLarge = TextStyle(fontSize = 16.sp, color = HighChessColors.Text, fontFamily = ff),
        bodyMedium = TextStyle(fontSize = 14.sp, color = HighChessColors.Text, fontFamily = ff),
        labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = ff),
    )
    val shapes = Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
    )
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
