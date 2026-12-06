package com.spasysol.seekercheck.ui

import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.spasysol.seekercheck.data.Verdict

/** Fierce, dark, ember-orange theme. No purple anywhere. */
val Ember = Color(0xFFFF6B1A)
val EmberDark = Color(0xFFC24E00)
val Charcoal = Color(0xFF141210)
val SurfaceDark = Color(0xFF1E1B18)
val SurfaceLight = Color(0xFF2A2622)
val BoneWhite = Color(0xFFF5F1EA)
val Muted = Color(0xFFA39E93)
val SafeGreen = Color(0xFF2ECC71)
val CautionAmber = Color(0xFFFFB020)
val DangerRed = Color(0xFFFF3B30)

private val SeekerColorScheme = darkColorScheme(
    primary = Ember,
    onPrimary = Color.White,
    secondary = Color(0xFFFFB300),
    background = Charcoal,
    surface = SurfaceDark,
    onBackground = BoneWhite,
    onSurface = BoneWhite,
    error = DangerRed,
)

private val SeekerTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    bodyMedium = TextStyle(fontSize = 15.sp),
    bodySmall = TextStyle(fontSize = 13.sp, color = Muted),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun SeekerCheckTheme(content: @Composable () -> Unit) {
    androidx.compose.material3.MaterialTheme(
        colorScheme = SeekerColorScheme,
        typography = SeekerTypography,
        content = content,
    )
}

fun Verdict.label(): String = when (this) {
    Verdict.SAFE -> "SAFE"
    Verdict.CAUTION -> "CAUTION"
    Verdict.HIGH_RISK -> "HIGH RISK"
    Verdict.UNKNOWN -> "UNKNOWN — MISSING DATA"
}

fun Verdict.color(): Color = when (this) {
    Verdict.SAFE -> SafeGreen
    Verdict.CAUTION -> CautionAmber
    Verdict.HIGH_RISK -> DangerRed
    Verdict.UNKNOWN -> Muted
}

fun fmtUsd(value: Double?): String = when (value) {
    null -> "missing"
    else -> when {
        value >= 1_000_000_000 -> "$${"%.2f".format(value / 1_000_000_000)}B"
        value >= 1_000_000 -> "$${"%.2f".format(value / 1_000_000)}M"
        value >= 1_000 -> "$${"%,.0f".format(value)}"
        value >= 1 -> "$${"%.2f".format(value)}"
        value > 0 -> "$${"%.6f".format(value)}"
        else -> "$0"
    }
}

fun fmtPct(value: Double?): String = value?.let { "%+.1f%%".format(it) } ?: "missing"

fun shortAddress(address: String): String =
    if (address.length <= 12) address else "${address.take(4)}…${address.takeLast(4)}"
