package com.pings.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pings.app.R

object PingsColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF0D0D0D)
    val SurfaceRaised = Color(0xFF151515)
    val Border = Color(0xFF262626)
    val TextDisplay = Color(0xFFFFFFFF)
    val TextPrimary = Color(0xFFECECEC)
    val TextSecondary = Color(0xFF999999)
    val TextMuted = Color(0xFF666666)
    val SignalRed = Color(0xFFD71921)
    val SignalRedSoft = Color(0xFF26090A)
    val OkGreen = Color(0xFF34D399)
    val WarnAmber = Color(0xFFF59E0B)
}

val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val SpaceMono = FontFamily(
    Font(R.font.space_mono_regular, FontWeight.Normal),
    Font(R.font.space_mono_bold, FontWeight.Bold)
)

private val DarkScheme = darkColorScheme(
    primary = PingsColors.SignalRed,
    onPrimary = Color.White,
    secondary = PingsColors.TextPrimary,
    onSecondary = Color.Black,
    background = PingsColors.Background,
    onBackground = PingsColors.TextPrimary,
    surface = PingsColors.Surface,
    onSurface = PingsColors.TextPrimary,
    surfaceVariant = PingsColors.SurfaceRaised,
    onSurfaceVariant = PingsColors.TextSecondary,
    outline = PingsColors.Border,
    error = PingsColors.SignalRed
)

private val PingsTypography = Typography(
    headlineLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = SpaceMono, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp),
    labelSmall = TextStyle(fontFamily = SpaceMono, fontWeight = FontWeight.Normal, fontSize = 10.sp, letterSpacing = 0.8.sp)
)

@Composable
fun PingsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = PingsTypography,
        content = content
    )
}
