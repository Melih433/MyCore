package com.melih.mycore.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object OneUiColors {
    val BlackBg = Color.Transparent
    val SolidBackdrop = Color(0xFF090612)

    // Saf Liquid Glass kart tonları
    val CardBg = Color(0x36130D24)
    val CardElevated = Color(0x4E21183A)
    val GlassSheenTop = Color(0x4AFFFFFF)
    val GlassBorderBright = Color(0x98FFFFFF)
    val GlassBorderMid = Color(0x28FFFFFF)
    val Divider = Color(0x2BFFFFFF)
    val TrackDark = Color(0x420B0718)

    val TextPrimary = Color(0xFFFBF8FF)
    val TextSecondary = Color(0xFFD2C8E4)
    val TextMuted = Color(0xFF9F94B8)

    val OptimizePillBg = Color(0xF0F6F2FF)
    val OptimizePillText = Color(0xFF140D24)

    val DeviceCareGreen = Color(0xFF4ADEA8)

    // Orijinal derinlikli, canlı ama patlak olmayan Liquid Glass bar paleti
    // 1. Pil: Derin Zümrüt -> Işıltılı Yeşim
    val BatteryBarStart = Color(0xFF0F5C48)
    val BatteryBarEnd = Color(0xFF28B88A)

    // 2. Pil Sağlığı: Kraliyet İndigosu -> Elektrik Safir-Lavanta
    val HealthBarStart = Color(0xFF2E277A)
    val HealthBarEnd = Color(0xFF6E65E8)

    // 3. Termal & İç Direnç: Derin Deniz Turkuazı -> Sıcak Gün Batımı Mercanı
    val ThermalBarStart = Color(0xFF15697A)
    val ThermalBarEnd = Color(0xFFE06348)

    val SamsungBlue = Color(0xFF60A5FA)
    val SamsungBlueSoft = Color(0xFFA5C8FF)
    val AmberWarn = Color(0xFFFBBF24)
    val CoralAlert = Color(0xFFFF6B57)
    val ChartBlue = Color(0xFF818CF8)
    val BypassCardBg = Color(0x52103628)
    val SwitchOffTrack = Color(0x555E547A)
    val SwitchOffThumb = Color(0xFFF2EEFA)
}

object OneUiMotion {
    val PressBounceSpring = spring<Float>(
        dampingRatio = 0.34f,
        stiffness = 235f
    )

    val BarFillSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessLow
    )

    val ScreenEnter: EnterTransition = slideInHorizontally(
        initialOffsetX = { it / 4 },
        animationSpec = tween(280, easing = FastOutSlowInEasing)
    ) + fadeIn(tween(220))

    val ScreenExit: ExitTransition = slideOutHorizontally(
        targetOffsetX = { -it / 6 },
        animationSpec = tween(240, easing = FastOutSlowInEasing)
    ) + fadeOut(tween(180))

    val PopEnter: EnterTransition = slideInHorizontally(
        initialOffsetX = { -it / 6 },
        animationSpec = tween(260, easing = FastOutSlowInEasing)
    ) + fadeIn(tween(200))

    val PopExit: ExitTransition = slideOutHorizontally(
        targetOffsetX = { it / 4 },
        animationSpec = tween(240, easing = FastOutSlowInEasing)
    ) + fadeOut(tween(180))

    val PopupEnter: EnterTransition = slideInVertically(
        initialOffsetY = { it },
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 220f)
    ) + scaleIn(
        initialScale = 0.80f,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 240f)
    ) + fadeIn(tween(220))

    val PopupExit: ExitTransition = slideOutVertically(
        targetOffsetY = { it },
        animationSpec = tween(260, easing = FastOutSlowInEasing)
    ) + scaleOut(targetScale = 0.84f, animationSpec = tween(220)) + fadeOut(tween(180))
}

val OneUiShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val OneUiTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 31.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 23.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
)

private val OneUiDarkScheme = darkColorScheme(
    primary = OneUiColors.SamsungBlue,
    onPrimary = Color.White,
    secondary = OneUiColors.DeviceCareGreen,
    onSecondary = Color.Black,
    background = OneUiColors.SolidBackdrop,
    surface = OneUiColors.CardBg,
    surfaceVariant = OneUiColors.CardElevated,
    onBackground = OneUiColors.TextPrimary,
    onSurface = OneUiColors.TextPrimary,
    onSurfaceVariant = OneUiColors.TextSecondary,
    outline = OneUiColors.Divider
)

@Composable
fun OneUiPilBakimiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OneUiDarkScheme,
        typography = OneUiTypography,
        shapes = OneUiShapes,
        content = content
    )
}
