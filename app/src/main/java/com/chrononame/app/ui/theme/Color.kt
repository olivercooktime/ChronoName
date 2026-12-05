package com.chrononame.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Light palette: Gallery Neutral Paper + Darkroom Amber Accent
val LightPrimary = Color(0xFFA85014)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFFAE4D3)
val LightOnPrimaryContainer = Color(0xFF3E1A00)

val LightSecondary = Color(0xFF5D5752)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFE7E2DC)
val LightOnSecondaryContainer = Color(0xFF1F1C19)

val LightBackground = Color(0xFFFAF9F7)
val LightOnBackground = Color(0xFF1A1A1C)
val LightSurface = Color(0xFFFAF9F7)
val LightOnSurface = Color(0xFF1A1A1C)
val LightSurfaceVariant = Color(0xFFEEEBE6)
val LightOnSurfaceVariant = Color(0xFF5B5A5F)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF4F2EE)
val LightSurfaceContainer = Color(0xFFEEEBE6)
val LightSurfaceContainerHigh = Color(0xFFE8E4DE)
val LightOutline = Color(0xFF828086)
val LightOutlineVariant = Color(0xFFDCD9D3)

val LightError = Color(0xFFB3261E)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFCE8E6)
val LightOnErrorContainer = Color(0xFF410E0B)

// Dark palette: OLED Darkroom Charcoal + Warm Amber Accent
val DarkPrimary = Color(0xFFEC9B5E)
val DarkOnPrimary = Color(0xFF3B1800)
val DarkPrimaryContainer = Color(0xFF582908)
val DarkOnPrimaryContainer = Color(0xFFFFE0C8)

val DarkSecondary = Color(0xFFC8C1B8)
val DarkOnSecondary = Color(0xFF302C28)
val DarkSecondaryContainer = Color(0xFF383430)
val DarkOnSecondaryContainer = Color(0xFFEAE4DC)

val DarkBackground = Color(0xFF111113)
val DarkOnBackground = Color(0xFFF2F0EC)
val DarkSurface = Color(0xFF111113)
val DarkOnSurface = Color(0xFFF2F0EC)
val DarkSurfaceVariant = Color(0xFF232328)
val DarkOnSurfaceVariant = Color(0xFFA6A4AB)
val DarkSurfaceContainerLowest = Color(0xFF0C0C0E)
val DarkSurfaceContainerLow = Color(0xFF18181B)
val DarkSurfaceContainer = Color(0xFF1E1E22)
val DarkSurfaceContainerHigh = Color(0xFF27272C)
val DarkOutline = Color(0xFF706E76)
val DarkOutlineVariant = Color(0xFF2F2E34)

val DarkError = Color(0xFFF28B82)
val DarkOnError = Color(0xFF601410)
val DarkErrorContainer = Color(0xFF491513)
val DarkOnErrorContainer = Color(0xFFFCE8E6)

@Immutable
data class SemanticColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val failed: Color,
    val failedContainer: Color,
    val onFailedContainer: Color,
)

val LightSemanticColors = SemanticColors(
    success = Color(0xFF236B47),
    successContainer = Color(0xFFE3F3EA),
    onSuccessContainer = Color(0xFF0D3822),
    warning = Color(0xFF945E00),
    warningContainer = Color(0xFFFCF0D6),
    onWarningContainer = Color(0xFF432800),
    failed = Color(0xFFB3261E),
    failedContainer = Color(0xFFFCE8E6),
    onFailedContainer = Color(0xFF4E0E0A),
)

val DarkSemanticColors = SemanticColors(
    success = Color(0xFF6FD09C),
    successContainer = Color(0xFF163826),
    onSuccessContainer = Color(0xFFC5F2D9),
    warning = Color(0xFFEAB958),
    warningContainer = Color(0xFF3C2B08),
    onWarningContainer = Color(0xFFFBE5B4),
    failed = Color(0xFFF28B82),
    failedContainer = Color(0xFF471614),
    onFailedContainer = Color(0xFFFDDAD6),
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }
