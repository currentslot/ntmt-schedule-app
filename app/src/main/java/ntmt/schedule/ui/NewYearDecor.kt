package ntmt.schedule.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ntmt.schedule.R
import ntmt.schedule.data.NewYear
import kotlin.random.Random
import kotlin.math.PI
import kotlin.math.sin

internal val LocalNewYear = compositionLocalOf { false }

@Composable
internal fun rememberNewYear(manual: Boolean) = produceState(NewYear.active(manual), manual) {
    while (true) {
        value = NewYear.active(manual)
        delay(30_000)
    }
}

@Composable
internal fun NewYearTree(modifier: Modifier) {
    Image(
        painterResource(R.drawable.new_year_tree),
        contentDescription = null,
        modifier = modifier,
    )
}

@Composable
internal fun Modifier.snowCap(
    inset: Dp = 12.dp,
    depth: Dp = 9.dp,
    top: Dp = 0.dp,
    startInset: Dp = inset,
): Modifier {
    if (!LocalNewYear.current) return this
    val snow = remember { SnowDrift(Random.nextInt()) }
    return drawWithCache {
        val edge = startInset.toPx()
        val capSize = Size((size.width - edge - inset.toPx()).coerceAtLeast(0f), depth.toPx())
        onDrawWithContent {
            drawContent()
            if (capSize.width > 0) {
                translate(left = edge, top = top.roundToPx().toFloat()) {
                    drawIntoCanvas { snow.draw(it.nativeCanvas, capSize.width, capSize.height) }
                }
            }
        }
    }
}

private data class PaperSheet(
    val start: Float,
    val drift: Float,
    val rise: Float,
    val width: Int,
    val rotation: Int,
    val delay: Float,
)

@Composable
internal fun VersionPaperBurst(trigger: Int, modifier: Modifier, onFinished: () -> Unit) {
    val progress = remember { Animatable(1f) }
    val sheets = remember(trigger) {
        val random = Random.Default
        List(8) { index ->
            PaperSheet(
                start = 0.14f + index * 0.10f + random.nextFloat() * 0.065f,
                drift = (random.nextFloat() - 0.5f) * 0.30f,
                rise = random.nextFloat() * 0.42f + 0.36f,
                width = random.nextInt(28, 44),
                rotation = random.nextInt(-100, 101),
                delay = index * 0.027f,
            )
        }
    }
    val paper = painterResource(R.drawable.version_paper_sheet)
    LaunchedEffect(trigger) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1450, easing = LinearEasing))
        onFinished()
    }
    Canvas(modifier.clipToBounds()) {
        val phase = progress.value
        if (phase >= 1f) return@Canvas
        sheets.forEachIndexed { index, sheet ->
            val flight = (phase - sheet.delay) / (1 - sheet.delay)
            if (flight <= 0f) return@forEachIndexed
            val width = sheet.width.dp.toPx()
            val height = width * 1.36f
            val flutter = sin((flight * 3.4f + index * 0.23f) * PI).toFloat()
            val center = Offset(
                size.width * (sheet.start + sheet.drift * flight) + width * 0.4f * flutter * flight,
                size.height + height - size.height * sheet.rise * 4 * flight * (1 - flight),
            )
            val opacity = ((1 - flight) * 2.6f).coerceIn(0f, 1f)
            rotate(sheet.rotation * flight + 19f * flutter * flight, pivot = center) {
                val origin = center - Offset(width / 2, height / 2)
                scale(scaleX = 0.79f + 0.21f * flutter, scaleY = 1f, pivot = center) {
                    translate(origin.x, origin.y) {
                        with(paper) { draw(Size(width, height), alpha = opacity) }
                    }
                }
            }
        }
    }
}
