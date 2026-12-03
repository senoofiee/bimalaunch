package com.ren42377.bimalaunch.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ren42377.bimalaunch.R

val AnthropicSerifDisplay = FontFamily(
    Font(R.font.anthropic_serif_display_regular, FontWeight.Normal),
    Font(R.font.anthropic_serif_display_medium, FontWeight.Medium),
    Font(R.font.anthropic_serif_display_semibold, FontWeight.SemiBold),
    Font(R.font.anthropic_serif_display_bold, FontWeight.Bold)
)

val AnthropicSerifText = FontFamily(
    Font(R.font.anthropic_serif_text_regular, FontWeight.Normal),
    Font(R.font.anthropic_serif_text_medium, FontWeight.Medium),
    Font(R.font.anthropic_serif_text_semibold, FontWeight.SemiBold),
    Font(R.font.anthropic_serif_text_bold, FontWeight.Bold)
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium)
)

val BimaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = AnthropicSerifDisplay,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 35.2.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = AnthropicSerifDisplay,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = AnthropicSerifDisplay,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = AnthropicSerifText,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = AnthropicSerifText,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.24).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = AnthropicSerifText,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.24).sp
    ),
    labelLarge = TextStyle(
        fontFamily = AnthropicSerifText,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = AnthropicSerifText,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = AnthropicSerifText,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.4.sp
    )
)
