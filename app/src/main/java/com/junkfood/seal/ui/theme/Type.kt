@file:OptIn(ExperimentalTextApi::class)

package com.junkfood.seal.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.junkfood.seal.R

val CairoFontFamily =
    FontFamily(
        Font(R.font.cairo_regular, FontWeight.Normal),
        Font(R.font.cairo_medium, FontWeight.Medium),
        Font(R.font.cairo_semibold, FontWeight.SemiBold),
        Font(R.font.cairo_bold, FontWeight.Bold),
    )

private fun TextStyle.cairo(weight: FontWeight? = null): TextStyle =
    this.copy(
        fontFamily = CairoFontFamily,
        fontWeight = weight ?: this.fontWeight,
        lineHeightStyle =
            LineHeightStyle(alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.None),
    )

val Typography =
    Typography().run {
        copy(
            bodyLarge = bodyLarge.cairo().applyLinebreak().applyTextDirection(),
            bodyMedium = bodyMedium.cairo().applyLinebreak().applyTextDirection(),
            bodySmall = bodySmall.cairo().applyLinebreak().applyTextDirection(),
            titleLarge = titleLarge.cairo(FontWeight.SemiBold).applyTextDirection(),
            titleMedium = titleMedium.cairo(FontWeight.SemiBold).applyTextDirection(),
            titleSmall = titleSmall.cairo(FontWeight.Medium).applyTextDirection(),
            headlineSmall = headlineSmall.cairo(FontWeight.Bold).applyTextDirection(),
            headlineMedium = headlineMedium.cairo(FontWeight.Bold).applyTextDirection(),
            headlineLarge = headlineLarge.cairo(FontWeight.Bold).applyTextDirection(),
            displaySmall = displaySmall.cairo(FontWeight.Bold).applyTextDirection(),
            displayMedium = displayMedium.cairo(FontWeight.Bold).applyTextDirection(),
            displayLarge = displayLarge.cairo(FontWeight.Bold).applyTextDirection(),
            labelLarge = labelLarge.cairo(FontWeight.Medium).applyTextDirection(),
            labelMedium = labelMedium.cairo(FontWeight.Medium).applyTextDirection(),
            labelSmall = labelSmall.cairo(FontWeight.Medium).applyTextDirection(),
        )
    }

private fun TextStyle.applyLinebreak(): TextStyle = this.copy(lineBreak = LineBreak.Paragraph)

private fun TextStyle.applyTextDirection(): TextStyle =
    this.copy(textDirection = TextDirection.Content)
