package app.tirgo.ui

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb

/** Who is speaking sets the color: cool for the other side, warm for the user, pale while paused. */
enum class Mood(val a: Color, val b: Color, val c: Color) {
    Other(Color(0xFFB9D3FF), Color(0xFF4A74FF), Color(0xFF3A2BA0)),
    Me(Color(0xFFFFD0B5), Color(0xFFFF6F47), Color(0xFFC22A6A)),
    Still(Color(0xFFD9DADF), Color(0xFFA3A6B0), Color(0xFF6B6E7A)),
}

private const val FLUID = """
uniform float2 size;
uniform float time;
uniform float level;
layout(color) uniform half4 a;
layout(color) uniform half4 b;
layout(color) uniform half4 c;

half4 main(float2 p) {
    float2 uv = (p - size * .5) / (size.x * .5);
    float r = length(uv);
    float angle = atan(uv.y, uv.x);
    float R = .66 + level * .13 + (.004 + level * .02) * sin(angle * 3. + time * 1.7) + (.003 + level * .014) * sin(angle * 5. - time * 2.3);
    float2 q = uv * 1.25;
    for (int i = 1; i < 4; i++) {
        q += (.42 / float(i)) * sin(q.yx * (1.6 + float(i)) + time * float2(.61, .83) + float(i) * 1.9);
    }
    float f = .5 + .5 * sin(q.x * 1.7 + q.y * 1.1);
    float g = .5 + .5 * sin(q.y * 2.1 - q.x * .8 + time * .3);
    float3 col = mix(float3(a.rgb), float3(b.rgb), smoothstep(.15, .85, f));
    col = mix(col, float3(c.rgb), smoothstep(.45, 1., g) * .85);
    float k = r / R;
    col *= 1. - .28 * smoothstep(.55, 1., k);                                   // the edge turns away
    col += .13 * exp(-6. * dot(uv - float2(-.20, -.30), uv - float2(-.20, -.30))); // soft light from above
    float body = 1. - smoothstep(R - .012, R + .012, r);
    float glow = (.10 + .35 * level) * exp(-max(r - R, 0.) * 11.) * (1. - smoothstep(.8, 1., r)) * (1. - body);
    float3 outc = clamp(col, 0., 1.) * body + float3(b.rgb) * glow;
    return half4(half3(outc), half(body + glow));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class Fluid {
    val shader = RuntimeShader(FLUID)
    val brush = ShaderBrush(shader)
}

@Composable fun Orb(mood: Mood, level: Float, moving: Boolean, modifier: Modifier) {
    val a by animateColorAsState(mood.a, tween(500), label = "a")
    val b by animateColorAsState(mood.b, tween(500), label = "b")
    val c by animateColorAsState(mood.c, tween(500), label = "c")
    val loud by animateFloatAsState(level, spring(dampingRatio = .75f, stiffness = 180f), label = "level")
    val now by rememberUpdatedState(loud)
    var time by remember { mutableFloatStateOf(0f) }
    if (moving && ValueAnimator.areAnimatorsEnabled()) LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) withFrameNanos { t ->
            time += (t - last) / 1e9f * (.55f + 2.2f * now) // a louder voice stirs it faster
            last = t
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val fluid = remember { Fluid() }
        Canvas(modifier) {
            fluid.shader.setFloatUniform("size", size.width, size.height)
            fluid.shader.setFloatUniform("time", time)
            fluid.shader.setFloatUniform("level", loud.coerceIn(0f, 1f))
            fluid.shader.setColorUniform("a", a.toArgb())
            fluid.shader.setColorUniform("b", b.toArgb())
            fluid.shader.setColorUniform("c", c.toArgb())
            drawRect(fluid.brush)
        }
    } else Canvas(modifier) {
        val r = size.minDimension / 2 * (.66f + loud * .13f)
        drawCircle(Brush.radialGradient(listOf(a, b, c), Offset(center.x - r * .3f, center.y - r * .45f), r * 1.7f), r)
    }
}
