package app.nightstand.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.nightstand.R
import app.nightstand.core.ClockFont
import app.nightstand.core.ClockLook

/** A typeface for the big time: its family, weight and spacing. */
data class ClockType(
    val family: FontFamily,
    val weight: FontWeight,
    val letterSpacing: TextUnit = (-0.02).em,
    /**
     * How far to move the digits up, as a fraction of the font size, for fonts that keep a lot of
     * room above their digits (Script), so they sit in the middle like the others.
     */
    val raiseEm: Float = 0f,
)

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int): FontFamily = FontFamily(
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight))),
)

private val Serif = FontFamily(Font(R.font.clock_dmserif))
private val Tall = FontFamily(Font(R.font.clock_bebas))
private val Rounded = variable(R.font.clock_comfortaa, 400)
private val Deco = FontFamily(Font(R.font.clock_poiret))
private val Retro = FontFamily(Font(R.font.clock_righteous))
private val Future = variable(R.font.clock_orbitron, 600)
private val Stencil = variable(R.font.clock_stencil, 700)
private val Script = FontFamily(Font(R.font.clock_pacifico))
private val Mono = FontFamily(Font(R.font.clock_spacemono, FontWeight.Bold))
private val Pixel = FontFamily(Font(R.font.clock_vt323))

fun clockTypeFor(font: ClockFont): ClockType = when (font) {
    ClockFont.CLASSIC -> ClockType(FontFamily.Default, FontWeight.Light)
    ClockFont.THIN -> ClockType(FontFamily.Default, FontWeight.Thin)
    ClockFont.HEAVY -> ClockType(FontFamily.Default, FontWeight.Black)
    ClockFont.SERIF -> ClockType(Serif, FontWeight.Normal, 0.sp)
    ClockFont.TALL -> ClockType(Tall, FontWeight.Normal, 0.01.em)
    ClockFont.ROUNDED -> ClockType(Rounded, FontWeight(400))
    ClockFont.DECO -> ClockType(Deco, FontWeight.Normal, 0.sp)
    ClockFont.RETRO -> ClockType(Retro, FontWeight.Normal, 0.sp)
    ClockFont.FUTURE -> ClockType(Future, FontWeight(600), 0.sp)
    ClockFont.STENCIL -> ClockType(Stencil, FontWeight(700), 0.sp)
    ClockFont.SCRIPT -> ClockType(Script, FontWeight.Normal, 0.sp, raiseEm = 0.3f)
    ClockFont.MONO -> ClockType(Mono, FontWeight.Bold, (-0.04).em)
    ClockFont.PIXEL -> ClockType(Pixel, FontWeight.Normal, 0.sp)
}

/**
 * The text style for the big time in [font] and [look], filled with [color] or [brush].
 * [glow] is the colour of the soft light behind the digits in the Glow look.
 */
fun clockStyle(
    font: ClockFont,
    look: ClockLook,
    color: Color = Color.Unspecified,
    brush: Brush? = null,
    glow: Color = color,
): TextStyle {
    val type = clockTypeFor(font)
    val style = TextStyle(
        color = color,
        fontFamily = type.family,
        fontWeight = type.weight,
        fontSynthesis = FontSynthesis.None,
        fontFeatureSettings = "tnum",
        letterSpacing = type.letterSpacing,
        drawStyle = if (look == ClockLook.OUTLINE) Stroke(width = 7f) else Fill,
        shadow = if (look == ClockLook.GLOW) Shadow(glow.copy(alpha = 0.85f), Offset.Zero, blurRadius = 60f) else null,
    )
    return if (brush != null) style.copy(brush = brush) else style
}

/** A row of font samples ("12" in each font, with its name), scrolling sideways. */
@Composable
fun ClockFontChooser(selected: ClockFont, color: Color, modifier: Modifier = Modifier, onSelect: (ClockFont) -> Unit) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ClockFont.entries.forEach { font ->
            val on = font == selected
            Column(
                Modifier
                    .width(78.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (on) Color(0xFF34343C) else Color(0xFF1C1C21))
                    .then(if (on) Modifier.border(2.dp, Color.White, RoundedCornerShape(16.dp)) else Modifier)
                    .noRippleClickable { onSelect(font) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "12",
                        style = clockStyle(font, ClockLook.SOLID, color).copy(fontSize = 32.sp, textAlign = TextAlign.Center),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { translationY = -clockTypeFor(font).raiseEm * 32.sp.toPx() },
                    )
                }
                Text(font.label, color = if (on) Color.White else Dim, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

/** Solid / Outline / Glow, as a small segmented control. */
@Composable
fun ClockLookChooser(selected: ClockLook, modifier: Modifier = Modifier, onSelect: (ClockLook) -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF2A2A31)).padding(3.dp),
    ) {
        ClockLook.entries.forEach { look ->
            val on = look == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (on) Color(0xFF4A4A54) else Color.Transparent)
                    .noRippleClickable { onSelect(look) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(look.label, color = if (on) Color.White else Dim, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}
