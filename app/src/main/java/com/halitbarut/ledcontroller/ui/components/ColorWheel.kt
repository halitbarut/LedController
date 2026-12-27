package com.halitbarut.ledcontroller.ui.components

import android.graphics.Color.HSVToColor
import android.graphics.Color.colorToHSV
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.halitbarut.ledcontroller.ui.parseColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val HUES = (0..6).map { Color.hsv((it * 60f) % 360f, 1f, 1f) }

/** Hue around the circle, saturation towards the edge. Brightness has its own slider. */
@Composable
fun ColorWheel(
    color: String,
    enabled: Boolean,
    label: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { contentDescription = label }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val pick = { position: Offset ->
                    val radius = min(size.width, size.height) / 2f
                    val x = position.x - size.width / 2f
                    val y = position.y - size.height / 2f
                    val hue = ((atan2(y, x) * 180 / PI).toFloat() + 360f) % 360f
                    val argb = HSVToColor(floatArrayOf(hue, (hypot(x, y) / radius).coerceIn(0f, 1f), 1f))
                    change("#%06X".format(argb and 0xFFFFFF))
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Corners outside the circle keep scrolling the page.
                    if (hypot(down.position.x - size.width / 2f, down.position.y - size.height / 2f) >
                        min(size.width, size.height) / 2f
                    ) return@awaitEachGesture
                    down.consume()
                    pick(down.position)
                    drag(down.id) {
                        it.consume()
                        pick(it.position)
                    }
                }
            }
    ) {
        val radius = size.minDimension / 2
        val alpha = if (enabled) 1f else 0.38f
        drawCircle(Brush.sweepGradient(HUES), radius, alpha = alpha)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), radius = radius), radius, alpha = alpha)

        val hsv = FloatArray(3).also { colorToHSV(parseColor(color).toArgb(), it) }
        val angle = hsv[0] * PI.toFloat() / 180
        val handle = 14.dp.toPx()
        val distance = (hsv[1] * radius).coerceAtMost(radius - handle)
        val position = center + Offset(cos(angle) * distance, sin(angle) * distance)
        drawCircle(parseColor(color), handle, position)
        drawCircle(Color.Black.copy(alpha = 0.3f), handle + 2.dp.toPx(), position, style = Stroke(1.dp.toPx()))
        drawCircle(Color.White, handle, position, style = Stroke(3.dp.toPx()))
    }
}
