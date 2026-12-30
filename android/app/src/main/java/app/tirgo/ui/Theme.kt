package app.tirgo.ui

import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import app.tirgo.R

@Immutable internal class Palette(val ground: Color, val ink: Color, val soft: Color, val line: Color, val me: Color)
internal val Dark = Palette(Color(0xFF0B0B0D), Color(0xFFF7F7F8), Color(0xFF92949D), Color(0xFF26272C), Color(0xFFFF9270))
internal val Light = Palette(Color(0xFFFFFFFF), Color(0xFF0B0B0D), Color(0xFF686B75), Color(0xFFE6E7EA), Color(0xFFC23B12))
internal val LocalPalette = staticCompositionLocalOf { Dark }

@OptIn(ExperimentalTextApi::class)
private fun heebo(w: Int) = Font(R.font.heebo, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
internal val Heebo = FontFamily(heebo(400), heebo(500), heebo(600))

@Composable fun TirgoTheme(content: @Composable () -> Unit) {
    val p = if (isSystemInDarkTheme()) Dark else Light
    CompositionLocalProvider(LocalPalette provides p, LocalLayoutDirection provides if (LocalConfiguration.current.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalTextStyle provides TextStyle(fontFamily = Heebo, color = p.ink, textDirection = TextDirection.Content), content = content)
}
