package com.bsg.littlelearners.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.theme.LLColors
import com.bsg.littlelearners.core.designsystem.theme.colorFromHex
import com.bsg.littlelearners.core.designsystem.theme.forText
import com.bsg.littlelearners.domain.model.QuestionVisual
import kotlin.random.Random

/** Text that renders Urdu in Nastaliq and Latin in Fredoka regardless of the UI language. */
@Composable
fun ScriptText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = text,
        modifier = modifier,
        style = style.forText(text),
        color = color,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
}

/** Large, rounded primary action sized for small hands. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 64.dp),
        shape = MaterialTheme.shapes.large,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp, pressedElevation = 1.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
        }
        ScriptText(text, style = MaterialTheme.typography.titleLarge, color = contentColor, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 56.dp), shape = MaterialTheme.shapes.large) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
        }
        ScriptText(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Standard screen frame with a friendly back button and soft background gradient. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = { ScriptText(title, style = MaterialTheme.typography.titleLarge, maxLines = 1) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack, modifier = Modifier.size(56.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), modifier = Modifier.size(30.dp))
                        }
                    }
                },
                actions = { actions() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), content = content)
    }
}

/** Soft cartoon sky background used behind every screen. */
@Composable
fun PlayfulBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFE6F4FF), LLColors.Cream, Color(0xFFFFF1DC)))),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // gentle decorative clouds/dots
            drawCircle(Color.White.copy(alpha = 0.7f), size.minDimension * 0.12f, Offset(size.width * 0.12f, size.height * 0.08f))
            drawCircle(Color.White.copy(alpha = 0.7f), size.minDimension * 0.09f, Offset(size.width * 0.22f, size.height * 0.1f))
            drawCircle(LLColors.Sunshine.copy(alpha = 0.25f), size.minDimension * 0.2f, Offset(size.width * 0.95f, size.height * 0.02f))
            drawCircle(LLColors.Leaf.copy(alpha = 0.10f), size.minDimension * 0.35f, Offset(size.width * 0.05f, size.height * 1.02f))
        }
        content()
    }
}

@Composable
fun StarRow(earned: Int, max: Int = 3, starSize: Dp = 44.dp, animate: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { contentDescription = "$earned of $max stars" }) {
        for (i in 1..max) {
            val target = if (i <= earned) 1f else 0.85f
            val scale by animateFloatAsState(target, tween(if (animate) 300 + i * 250 else 0), label = "star$i")
            Icon(
                Icons.Rounded.Star, contentDescription = null,
                tint = if (i <= earned) LLColors.Sunshine else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                modifier = Modifier.size(starSize).scale(scale),
            )
        }
    }
}

@Composable
fun StarBadge(count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(LLColors.Sunshine.copy(alpha = 0.3f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFE0A100), modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(4.dp))
        Text(count.toString(), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun ProgressRing(progress: Float, color: Color, modifier: Modifier = Modifier, stroke: Dp = 6.dp) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600), label = "ring")
    Canvas(modifier) {
        val s = stroke.toPx()
        val arcSize = Size(size.width - s, size.height - s)
        drawArc(color.copy(alpha = 0.18f), 0f, 360f, false, Offset(s / 2, s / 2), arcSize, style = Stroke(s))
        drawArc(color, -90f, 360f * animated, false, Offset(s / 2, s / 2), arcSize, style = Stroke(s, cap = StrokeCap.Round))
    }
}

@Composable
fun ChildProgressBar(progress: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.tertiary) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().heightIn(min = 14.dp).clip(CircleShape),
        color = color,
        trackColor = color.copy(alpha = 0.18f),
        strokeCap = StrokeCap.Round,
    )
}

/** Falling confetti for celebrations; plays once over [durationMs]. */
@Composable
fun Confetti(modifier: Modifier = Modifier, durationMs: Int = 1800) {
    val pieces = remember {
        val colors = listOf(LLColors.Sunshine, LLColors.Berry, LLColors.Sky, LLColors.Leaf, LLColors.Grape, LLColors.Tangerine)
        List(70) { Triple(Random.nextFloat(), Random.nextFloat() * 0.4f, colors.random()) to (Random.nextFloat() * 360f) }
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMs, easing = LinearEasing)) }
    Canvas(modifier.fillMaxSize()) {
        val p = progress.value
        pieces.forEach { (spec, rot) ->
            val (x, delay, color) = spec
            val t = ((p - delay) / (1f - delay)).coerceIn(0f, 1f)
            if (t <= 0f) return@forEach
            val cx = size.width * x + kotlin.math.sin((t * 6f + x * 10f).toDouble()).toFloat() * 24f
            val cy = -20f + t * (size.height + 40f)
            rotate(rot + t * 540f, Offset(cx, cy)) {
                drawRect(color.copy(alpha = 1f - t * 0.3f), Offset(cx - 7f, cy - 4f), Size(14f, 8f))
            }
        }
    }
}

/**
 * Renders a [QuestionVisual]: big text (letters, words), an emoji illustration repeated `count`
 * times for counting, and/or a colour swatch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuestionVisualView(visual: QuestionVisual, modifier: Modifier = Modifier, large: Boolean = true) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        visual.colorHex?.let { hex ->
            Box(
                Modifier
                    .size(if (large) 140.dp else 64.dp)
                    .clip(CircleShape)
                    .background(colorFromHex(hex))
                    .border(4.dp, Color.White, CircleShape)
                    .semantics { contentDescription = "colour swatch" },
            )
        }
        visual.emoji?.let { emoji ->
            if (visual.count > 1) {
                val perRow = when {
                    visual.count <= 5 -> visual.count
                    visual.count <= 10 -> 5
                    else -> 5
                }
                val emojiSize = when {
                    !large -> 28.sp
                    visual.count <= 5 -> 54.sp
                    visual.count <= 10 -> 44.sp
                    else -> 32.sp
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    maxItemsInEachRow = perRow,
                    modifier = Modifier.semantics { contentDescription = "${visual.count} pictures" },
                ) {
                    repeat(visual.count) { Text(emoji, fontSize = emojiSize) }
                }
            } else {
                Text(emoji, fontSize = if (large) 110.sp else 44.sp, modifier = Modifier.semantics { contentDescription = "picture" })
            }
        }
        visual.text?.let { text ->
            val style = when {
                !large -> MaterialTheme.typography.titleLarge
                text.length <= 3 -> MaterialTheme.typography.displayLarge.copy(fontSize = 96.sp, lineHeight = 108.sp)
                text.length <= 12 -> MaterialTheme.typography.displaySmall
                else -> MaterialTheme.typography.headlineMedium
            }
            ScriptText(text, style = style, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    ScriptText(text, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, modifier = modifier.padding(vertical = 8.dp))
}

@Composable
fun InfoCard(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = color),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
