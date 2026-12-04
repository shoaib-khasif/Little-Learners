package com.bsg.littlelearners.core.designsystem.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bsg.littlelearners.core.designsystem.theme.LLColors
import com.bsg.littlelearners.domain.engine.OwlMood

/**
 * "Hoot", the Little Learners owl – an original vector drawing (no third-party artwork).
 * Expression and motion change with [mood]; motion is gentle (small bob, occasional blink).
 */
@Composable
fun OwlMascot(mood: OwlMood, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    val transition = rememberInfiniteTransition(label = "owl")
    val bob by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (mood == OwlMood.CELEBRATING) 380 else 1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    val blink by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600), RepeatMode.Restart),
        label = "blink",
    )
    Canvas(modifier.size(size).semantics { contentDescription = "Hoot the owl" }) {
        val lift = if (mood == OwlMood.CELEBRATING) bob * this.size.height * 0.08f else bob * this.size.height * 0.025f
        val tilt = when (mood) {
            OwlMood.CONFUSED -> -10f
            OwlMood.LISTENING -> 8f
            else -> 0f
        }
        translate(top = -lift) {
            rotate(tilt) { drawOwl(mood, eyesClosed = blink > 0.96f && mood != OwlMood.SLEEPY) }
        }
    }
}

private fun DrawScope.drawOwl(mood: OwlMood, eyesClosed: Boolean) {
    val w = size.width
    val h = size.height
    val brown = LLColors.OwlBrown
    val belly = LLColors.OwlBelly
    val beak = LLColors.Tangerine
    val ink = LLColors.Ink

    // ear tufts
    listOf(0.22f to -1f, 0.78f to 1f).forEach { (x, dir) ->
        val p = Path().apply {
            moveTo(w * x - w * 0.08f * dir, h * 0.24f)
            lineTo(w * x + w * 0.06f * dir, h * 0.04f)
            lineTo(w * x + w * 0.12f * dir, h * 0.26f)
            close()
        }
        drawPath(p, brown)
    }
    // wings (raised when celebrating)
    val wingLift = if (mood == OwlMood.CELEBRATING) -h * 0.18f else 0f
    drawOval(brown.copy(alpha = 0.9f), Offset(w * 0.02f, h * 0.42f + wingLift), Size(w * 0.24f, h * 0.38f))
    drawOval(brown.copy(alpha = 0.9f), Offset(w * 0.74f, h * 0.42f + wingLift), Size(w * 0.24f, h * 0.38f))
    // body + belly
    drawOval(brown, Offset(w * 0.12f, h * 0.16f), Size(w * 0.76f, h * 0.8f))
    drawOval(belly, Offset(w * 0.28f, h * 0.48f), Size(w * 0.44f, h * 0.44f))
    // belly feathers
    for (row in 0..1) for (col in 0..2) {
        val cx = w * (0.38f + col * 0.12f - row * 0.06f)
        val cy = h * (0.62f + row * 0.1f)
        drawArc(brown.copy(alpha = 0.35f), 20f, 140f, false, Offset(cx - w * 0.04f, cy - h * 0.03f), Size(w * 0.08f, h * 0.05f), style = Stroke(w * 0.012f, cap = StrokeCap.Round))
    }
    // eyes
    val eyeR = w * 0.15f
    val leftEye = Offset(w * 0.36f, h * 0.38f)
    val rightEye = Offset(w * 0.64f, h * 0.38f)
    listOf(leftEye, rightEye).forEach { c ->
        drawCircle(Color.White, eyeR, c)
        drawCircle(ink.copy(alpha = 0.15f), eyeR, c, style = Stroke(w * 0.012f))
    }
    val happyEyes = mood == OwlMood.HAPPY || mood == OwlMood.CELEBRATING
    when {
        mood == OwlMood.SLEEPY || eyesClosed -> listOf(leftEye, rightEye).forEach { c ->
            drawLine(ink, Offset(c.x - eyeR * 0.55f, c.y), Offset(c.x + eyeR * 0.55f, c.y), w * 0.03f, StrokeCap.Round)
        }
        happyEyes -> listOf(leftEye, rightEye).forEach { c ->
            drawArc(ink, 200f, 140f, false, Offset(c.x - eyeR * 0.55f, c.y - eyeR * 0.25f), Size(eyeR * 1.1f, eyeR * 0.9f), style = Stroke(w * 0.035f, cap = StrokeCap.Round))
        }
        else -> {
            val look = if (mood == OwlMood.THINKING) Offset(eyeR * 0.3f, -eyeR * 0.3f) else Offset.Zero
            listOf(leftEye, rightEye).forEach { c ->
                drawCircle(ink, eyeR * 0.48f, c + look)
                drawCircle(Color.White, eyeR * 0.16f, c + look + Offset(-eyeR * 0.15f, -eyeR * 0.18f))
            }
        }
    }
    // eyebrows for confused / encouraging
    if (mood == OwlMood.CONFUSED) {
        drawLine(ink, Offset(rightEye.x - eyeR * 0.6f, rightEye.y - eyeR * 1.25f), Offset(rightEye.x + eyeR * 0.6f, rightEye.y - eyeR * 1.05f), w * 0.025f, StrokeCap.Round)
    }
    if (mood == OwlMood.ENCOURAGING) {
        listOf(leftEye, rightEye).forEach { c ->
            drawArc(ink, 210f, 120f, false, Offset(c.x - eyeR * 0.7f, c.y - eyeR * 1.45f), Size(eyeR * 1.4f, eyeR * 0.8f), style = Stroke(w * 0.022f, cap = StrokeCap.Round))
        }
    }
    // beak
    val beakPath = Path().apply {
        moveTo(w * 0.45f, h * 0.48f)
        lineTo(w * 0.55f, h * 0.48f)
        lineTo(w * 0.5f, h * 0.58f)
        close()
    }
    drawPath(beakPath, beak)
    // rosy cheeks
    drawCircle(LLColors.Berry.copy(alpha = 0.25f), w * 0.045f, Offset(w * 0.25f, h * 0.5f))
    drawCircle(LLColors.Berry.copy(alpha = 0.25f), w * 0.045f, Offset(w * 0.75f, h * 0.5f))
    // feet
    drawOval(beak, Offset(w * 0.34f, h * 0.92f), Size(w * 0.12f, h * 0.06f))
    drawOval(beak, Offset(w * 0.54f, h * 0.92f), Size(w * 0.12f, h * 0.06f))
    // listening: a little sound wave next to the ear
    if (mood == OwlMood.LISTENING) {
        for (i in 1..2) {
            drawArc(LLColors.Sky, -40f, 80f, false, Offset(w * (0.84f + i * 0.03f), h * (0.24f - i * 0.03f)), Size(w * 0.1f * i, h * 0.16f * i), style = Stroke(w * 0.02f, cap = StrokeCap.Round))
        }
    }
}

/** Owl with a speech bubble – the main way the app "talks" to the child. */
@Composable
fun OwlSays(message: String, mood: OwlMood, modifier: Modifier = Modifier, owlSize: Dp = 88.dp) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OwlMascot(mood, size = owlSize)
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 24.dp, bottomEnd = 24.dp, bottomStart = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 3.dp,
            modifier = Modifier.weight(1f),
        ) {
            ScriptText(message, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
}
