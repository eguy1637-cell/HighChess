package com.zetro.highchess.core

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object HighChessColors {
    val Background = Color(0xFF161512)
    val Surface = Color(0xFF262421)
    val SurfaceHigh = Color(0xFF322F2B)
    val Primary = Color(0xFFE6915C)
    val Brown = Color(0xFF9A6A43)
    val BrownDark = Color(0xFF6B4A2F)
    val OnPrimary = Color(0xFF1E1209)
    val Text = Color(0xFFF2EFE9)
    val Muted = Color(0xFFB3AAA0)
    val Error = Color(0xFFE06C6C)
    val Success = Color(0xFF7CB56A)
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
    )
}

val LocalBoardPalette = staticCompositionLocalOf { boardPalette("brown", emptyMap()) }

@Composable
fun HighChessTheme(overrides: Map<String, String>, content: @Composable () -> Unit) {
    val bg = parseHex(overrides["background"], HighChessColors.Background)
    val surface = parseHex(overrides["surface"], HighChessColors.Surface)
    val primary = parseHex(overrides["primary"], HighChessColors.Primary)
    val text = parseHex(overrides["text"], HighChessColors.Text)
    val scheme = darkColorScheme(
        primary = primary,
        onPrimary = HighChessColors.OnPrimary,
        secondary = HighChessColors.Brown,
        onSecondary = text,
        background = bg,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = HighChessColors.SurfaceHigh,
        onSurfaceVariant = HighChessColors.Muted,
        error = HighChessColors.Error,
    )
    val typography = Typography(
        headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = text),
        titleLarge = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Medium, color = text),
        titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = text),
        bodyLarge = TextStyle(fontSize = 16.sp, color = text),
        bodyMedium = TextStyle(fontSize = 14.sp, color = text),
        labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
    )
    CompositionLocalProvider(LocalBoardPalette provides boardPalette("brown", emptyMap())) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
