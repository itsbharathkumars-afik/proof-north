package app.liquorcompass.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.liquorcompass.ui.theme.AlignGreen
import app.liquorcompass.ui.theme.Amber
import app.liquorcompass.ui.theme.DialMuted
import app.liquorcompass.ui.theme.DialText
import app.liquorcompass.ui.theme.NorthRed
import kotlin.math.cos
import kotlin.math.sin

private class DialLabel(val angle: Float, val layout: TextLayoutResult, val cardinal: Boolean)

/**
 * A compass card that turns with the phone (N always points north) plus a needle
 * pointing at the store. The needle turns green when you're facing the store.
 *
 * @param headingDeg phone heading, true north
 * @param targetBearingDeg true bearing to the store, or null for a plain north needle
 */
@Composable
fun CompassDial(
    headingDeg: Float,
    targetBearingDeg: Float?,
    aligned: Boolean,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val labels = remember(measurer) {
        val cardinal = TextStyle(color = DialText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        val degrees = TextStyle(color = DialMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        buildList {
            add(DialLabel(0f, measurer.measure("N", cardinal.copy(color = NorthRed)), true))
            add(DialLabel(90f, measurer.measure("E", cardinal), true))
            add(DialLabel(180f, measurer.measure("S", cardinal), true))
            add(DialLabel(270f, measurer.measure("W", cardinal), true))
            for (a in 30 until 360 step 30) {
                if (a % 90 != 0) add(DialLabel(a.toFloat(), measurer.measure(a.toString(), degrees), false))
            }
        }
    }
    val needleColor by animateColorAsState(if (aligned) AlignGreen else Amber, label = "needle")

    Canvas(modifier) {
        val r = size.minDimension / 2f
        val dialR = r * 0.92f
        val c = center

        // Bezel
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFF262A31), Color(0xFF131519)), center = c, radius = dialR),
            radius = dialR,
            center = c,
        )
        drawCircle(Color(0xFF3A3F47), radius = dialR, center = c, style = Stroke(width = 2.dp.toPx()))

        // The card rotates opposite to the phone, like a real compass.
        rotate(-headingDeg, c) {
            drawTicks(c, dialR)
            labels.forEach { label ->
                val radius = if (label.cardinal) dialR * 0.66f else dialR * 0.72f
                rotate(label.angle, c) {
                    drawText(
                        label.layout,
                        topLeft = Offset(
                            c.x - label.layout.size.width / 2f,
                            c.y - radius - label.layout.size.height / 2f,
                        ),
                    )
                }
            }
            // Store marker on the rim.
            if (targetBearingDeg != null) {
                val inset = dialR * 0.985f
                drawArc(
                    color = needleColor,
                    startAngle = targetBearingDeg - 90f - 6f,
                    sweepAngle = 12f,
                    useCenter = false,
                    topLeft = Offset(c.x - inset, c.y - inset),
                    size = Size(inset * 2, inset * 2),
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }

        // Fixed lubber mark: the direction the phone is pointing.
        val lubber = Path().apply {
            moveTo(c.x, c.y - dialR * 0.97f)
            lineTo(c.x + r * 0.045f, c.y - r)
            lineTo(c.x - r * 0.045f, c.y - r)
            close()
        }
        drawPath(lubber, DialText)

        if (targetBearingDeg != null) {
            rotate(targetBearingDeg - headingDeg, c) { drawNeedle(c, dialR, needleColor) }
        } else {
            rotate(-headingDeg, c) { drawNeedle(c, dialR, NorthRed.copy(alpha = 0.6f)) }
        }
        drawCircle(Color(0xFF2C3038), radius = dialR * 0.075f, center = c)
        drawCircle(needleColor, radius = dialR * 0.035f, center = c)
    }
}

private fun DrawScope.drawTicks(c: Offset, dialR: Float) {
    val outer = dialR * 0.95f
    for (deg in 0 until 360 step 2) {
        val length: Float
        val width: Float
        val color: Color
        when {
            deg == 0 -> { length = dialR * 0.11f; width = 3.dp.toPx(); color = NorthRed }
            deg % 30 == 0 -> { length = dialR * 0.11f; width = 2.5.dp.toPx(); color = DialText }
            deg % 10 == 0 -> { length = dialR * 0.075f; width = 1.6.dp.toPx(); color = Color(0xFFB7BCC2) }
            else -> { length = dialR * 0.04f; width = 1.dp.toPx(); color = Color(0xFF6B7178) }
        }
        val rad = Math.toRadians(deg.toDouble())
        val s = sin(rad).toFloat()
        val co = cos(rad).toFloat()
        drawLine(
            color = color,
            start = Offset(c.x + outer * s, c.y - outer * co),
            end = Offset(c.x + (outer - length) * s, c.y - (outer - length) * co),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
    }
}

/** Diamond needle: coloured half points at the target, grey tail behind. */
private fun DrawScope.drawNeedle(c: Offset, dialR: Float, color: Color) {
    val tipY = c.y - dialR * 0.56f
    val tailY = c.y + dialR * 0.40f
    val hw = dialR * 0.085f
    val front = Path().apply { moveTo(c.x, tipY); lineTo(c.x + hw, c.y); lineTo(c.x - hw, c.y); close() }
    val frontShade = Path().apply { moveTo(c.x, tipY); lineTo(c.x + hw, c.y); lineTo(c.x, c.y); close() }
    val back = Path().apply { moveTo(c.x, tailY); lineTo(c.x + hw, c.y); lineTo(c.x - hw, c.y); close() }
    val backShade = Path().apply { moveTo(c.x, tailY); lineTo(c.x + hw, c.y); lineTo(c.x, c.y); close() }
    drawPath(back, Color(0xFF4A4F57))
    drawPath(backShade, Color(0xFF3A3E45))
    drawPath(front, color)
    drawPath(frontShade, Color.Black.copy(alpha = 0.18f))
}
