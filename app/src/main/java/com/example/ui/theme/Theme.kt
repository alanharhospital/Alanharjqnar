package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightMedicalColorScheme = lightColorScheme(
    primary = MedicalNavy,
    onPrimary = PureWhite,
    primaryContainer = SoftIceBlue,
    onPrimaryContainer = MedicalNavy,
    secondary = ClinicalTeal,
    onSecondary = PureWhite,
    secondaryContainer = SoftTealTint,
    onSecondaryContainer = ClinicalTeal,
    tertiary = ClinicalSky,
    onTertiary = PureWhite,
    background = ClinicalPaper,
    onBackground = DeepSlateText,
    surface = PureWhite,
    onSurface = DeepSlateText,
    surfaceVariant = SoftIceBlue,
    onSurfaceVariant = MutedSlateText,
    outline = SlateOutline,
    error = UrgentCrimson,
    onError = PureWhite,
    errorContainer = UrgentCrimsonBg,
    onErrorContainer = UrgentCrimson
)

private val DarkMedicalColorScheme = darkColorScheme(
    primary = ColorTokens.DarkPrimary,
    onPrimary = IcuMidnight,
    primaryContainer = ColorTokens.DarkPrimaryContainer,
    onPrimaryContainer = LightInk,
    secondary = LuminousTeal,
    onSecondary = IcuMidnight,
    secondaryContainer = ColorTokens.DarkSecondaryContainer,
    onSecondaryContainer = LuminousTeal,
    tertiary = ClinicalSky,
    onTertiary = IcuMidnight,
    background = IcuMidnight,
    onBackground = LightInk,
    surface = IcuSurface,
    onSurface = LightInk,
    surfaceVariant = IcuElevated,
    onSurfaceVariant = MutedLightInk,
    outline = IcuBorder,
    error = ColorTokens.DarkError,
    onError = IcuMidnight,
    errorContainer = ColorTokens.DarkErrorContainer,
    onErrorContainer = ColorTokens.DarkError
)

/**
 * ICU Night — the bedside palette for overnight shifts.
 *
 * Deliberately a *third* mode rather than a repaint of [DarkMedicalColorScheme]: the clinical
 * journal screens are optimised for reading, this one is optimised for a dim ward at 03:00 —
 * a near-black neutral background (#0D1117) that does not bloom on an LCD, near-white type
 * (#F0F6FC) at full contrast, and amber/cyan accents that survive a tired eye and a scuffed
 * screen protector. Contrast ratios against #0D1117: #F0F6FC ≈ 15.9:1, amber ≈ 11.4:1,
 * cyan ≈ 12.6:1 — all far above the 4.5:1 AA floor.
 */
private val IcuNightBackground = androidx.compose.ui.graphics.Color(0xFF0D1117)
private val IcuNightSurface = androidx.compose.ui.graphics.Color(0xFF161B22)
private val IcuNightElevated = androidx.compose.ui.graphics.Color(0xFF1F262E)
private val IcuNightBorder = androidx.compose.ui.graphics.Color(0xFF30363D)
private val IcuNightInk = androidx.compose.ui.graphics.Color(0xFFF0F6FC)
private val IcuNightMutedInk = androidx.compose.ui.graphics.Color(0xFF9BA7B4)
private val IcuNightAmber = androidx.compose.ui.graphics.Color(0xFFFFB020)
private val IcuNightCyan = androidx.compose.ui.graphics.Color(0xFF39D0D8)

private val IcuNightColorScheme = darkColorScheme(
    primary = IcuNightCyan,
    onPrimary = IcuNightBackground,
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF0B3B3F),
    onPrimaryContainer = IcuNightInk,
    secondary = IcuNightAmber,
    onSecondary = IcuNightBackground,
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF3D2A06),
    onSecondaryContainer = IcuNightAmber,
    tertiary = IcuNightAmber,
    onTertiary = IcuNightBackground,
    background = IcuNightBackground,
    onBackground = IcuNightInk,
    surface = IcuNightSurface,
    onSurface = IcuNightInk,
    surfaceVariant = IcuNightElevated,
    onSurfaceVariant = IcuNightMutedInk,
    outline = IcuNightBorder,
    error = androidx.compose.ui.graphics.Color(0xFFFF6B6B),
    onError = IcuNightBackground,
    errorContainer = androidx.compose.ui.graphics.Color(0xFF4A1518),
    onErrorContainer = androidx.compose.ui.graphics.Color(0xFFFFB4B4)
)

/**
 * Gateway Dark — the official web gateway's palette, as a Material colour scheme (PR-003).
 *
 * The Al-Qahwi assistant tab is painted with this regardless of the app-wide theme choice, because the
 * owner's requirement is that the phone screen matches the page: the gateway is `#0B132B` with a
 * `#2DD4BF` accent, and an assistant tab that switches to a light card when the phone is in light mode
 * is not the same product. It is applied to that one section rather than app-wide — repainting the
 * whole clinical journal would restyle screens nobody asked to change.
 */
val GatewayDarkColorScheme = darkColorScheme(
    primary = GatewayTeal,
    onPrimary = GatewayNavy,
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF13315C),
    onPrimaryContainer = LightInk,
    secondary = GatewayTeal,
    onSecondary = GatewayNavy,
    tertiary = ClinicalSky,
    onTertiary = GatewayNavy,
    background = GatewayNavy,
    onBackground = LightInk,
    surface = androidx.compose.ui.graphics.Color(0xFF13203D),
    onSurface = LightInk,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF1C2A47),
    onSurfaceVariant = MutedLightInk,
    outline = androidx.compose.ui.graphics.Color(0xFF3A506B),
    error = androidx.compose.ui.graphics.Color(0xFFFF8A80),
    onError = GatewayNavy,
    errorContainer = androidx.compose.ui.graphics.Color(0xFF4A1518),
    onErrorContainer = androidx.compose.ui.graphics.Color(0xFFFFB4B4)
)

/** Triage accents — red = resuscitation, amber = first-hour, green = stable ward. */
object IcuTriageColors {
    val Critical = androidx.compose.ui.graphics.Color(0xFFFF5C5C)
    val CriticalContainer = androidx.compose.ui.graphics.Color(0xFF3D1013)
    val Urgent = androidx.compose.ui.graphics.Color(0xFFFFB020)
    val UrgentContainer = androidx.compose.ui.graphics.Color(0xFF3D2A06)
    val Stable = androidx.compose.ui.graphics.Color(0xFF3FB950)
    val StableContainer = androidx.compose.ui.graphics.Color(0xFF0F2E1A)
}

/** True when [themeMode] selects the ICU bedside palette. */
fun isIcuNightMode(themeMode: String): Boolean = themeMode == "icu_night"

private object ColorTokens {
    val DarkPrimary = androidx.compose.ui.graphics.Color(0xFF60A5FA)
    val DarkPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF1E3A5F)
    val DarkSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF134E4A)
    val DarkError = androidx.compose.ui.graphics.Color(0xFFFCA5A5)
    val DarkErrorContainer = androidx.compose.ui.graphics.Color(0xFF7F1D1D)
}

val JournalShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun AlAnharJournalTheme(
    themeMode: String = "system",
    isArabic: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "dark", "icu_night" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colorScheme = when {
        isIcuNightMode(themeMode) -> IcuNightColorScheme
        darkTheme -> DarkMedicalColorScheme
        else -> LightMedicalColorScheme
    }
    val typography = buildJournalTypography(isArabic = isArabic)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = JournalShapes,
        content = content
    )
}
