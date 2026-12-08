package dev.luniko.thorsheet.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luniko.thorsheet.dice.Advantage
import dev.luniko.thorsheet.dice.Dice
import dev.luniko.thorsheet.dice.Face
import dev.luniko.thorsheet.dice.Roll
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Points of a die's silhouette in a unit square: d4 triangle, d6 square, d8 diamond, d10 kite, d12 pentagon, d20 hexagon. */
private fun silhouette(sides: Int): List<Offset> = when (sides) {
    4 -> regular(3, 0.08f)
    6 -> listOf(Offset(0.14f, 0.14f), Offset(0.86f, 0.14f), Offset(0.86f, 0.86f), Offset(0.14f, 0.86f))
    8 -> listOf(Offset(0.5f, 0.02f), Offset(0.95f, 0.5f), Offset(0.5f, 0.98f), Offset(0.05f, 0.5f))
    10 -> listOf(Offset(0.5f, 0.02f), Offset(0.96f, 0.42f), Offset(0.5f, 0.98f), Offset(0.04f, 0.42f))
    12 -> regular(5, 0.04f)
    20 -> regular(6, 0.04f)
    else -> regular(10, 0.04f)
}

private fun regular(n: Int, inset: Float): List<Offset> {
    val r = 0.5f - inset
    return List(n) { i ->
        val a = -PI / 2 + i * 2 * PI / n
        Offset(0.5f + r * cos(a).toFloat(), 0.5f + r * sin(a).toFloat() + if (n == 3) 0.08f else 0f)
    }
}

/** A polyhedral die drawn as its shape, with a number or label on it. */
@Composable
fun DieShape(
    sides: Int,
    text: String,
    size: Dp,
    fill: Color,
    outline: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    fontSize: Int = (size.value * 0.34f).toInt(),
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val pts = silhouette(sides).map { Offset(it.x * this.size.width, it.y * this.size.height) }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                pts.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(path, fill)
            drawPath(path, outline, style = Stroke(width = 2.dp.toPx()))
            // Facet hint on the d20, like the real thing.
            if (sides == 20) {
                val inner = Path().apply {
                    moveTo(this@Canvas.size.width * 0.5f, this@Canvas.size.height * 0.18f)
                    lineTo(this@Canvas.size.width * 0.80f, this@Canvas.size.height * 0.68f)
                    lineTo(this@Canvas.size.width * 0.20f, this@Canvas.size.height * 0.68f)
                    close()
                }
                drawPath(inner, outline.copy(alpha = 0.35f), style = Stroke(width = 1.dp.toPx()))
            }
        }
        Text(
            text, color = textColor, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.padding(top = if (sides == 4) (size.value * 0.12f).dp else 0.dp),
        )
    }
}

/** A die on the tray picker: tap adds one to the pool, long-press takes one away. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DieButton(sides: Int, count: Int, onAdd: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val active = count > 0
    Box(
        modifier
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
                RoundedCornerShape(14.dp),
            )
            .combinedClickable(
                onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onAdd() },
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onRemove() },
            )
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DieShape(
                sides, if (sides == 100) "%" else "$sides", 36.dp,
                fill = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                outline = MaterialTheme.colorScheme.primary,
                textColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                fontSize = 13,
            )
            Text("d$sides", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (active) {
            Text(
                "$count", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                    .background(MaterialTheme.colorScheme.secondary, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

/**
 * The fixed result area: the last roll's dice laid out on a felt tray, the total and its breakdown.
 * It never covers anything; tap it to roll the same thing again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiceTray(
    roll: Roll?,
    advantage: Advantage,
    onAdvantage: (Advantage) -> Unit,
    onReroll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var tumbling by remember { mutableStateOf(false) }
    var tumbleFaces by remember { mutableStateOf(emptyList<Face>()) }
    val pop = remember { Animatable(1f) }

    LaunchedEffect(roll?.time) {
        if (roll == null) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        try {
            tumbling = true
            repeat(5) {
                tumbleFaces = roll.faces.map { it.copy(value = Dice.die(it.sides)) }
                delay(45)
            }
        } finally {
            tumbling = false
        }
        pop.snapTo(1.25f)
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
    }

    Column(
        modifier
            .background(Color(0xFF14231C), RoundedCornerShape(16.dp)) // dark green felt
            .combinedClickableCompat(onReroll)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                roll?.label ?: "Tap dice to build a roll",
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            AdvantageToggle(advantage, onAdvantage)
        }
        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(
                Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp), maxItemsInEachRow = 8,
            ) {
                val faces = if (tumbling) tumbleFaces else roll?.faces.orEmpty()
                faces.take(12).forEach { f ->
                    val crit = !tumbling && f.sides == 20 && !f.dropped && f.value == 20
                    val fumble = !tumbling && f.sides == 20 && !f.dropped && f.value == 1
                    DieShape(
                        f.sides, "${f.value}", 34.dp,
                        fill = when { crit -> Crit; fumble -> Fumble; else -> Color(0xFFF2E6CE) }
                            .copy(alpha = if (f.dropped) 0.25f else 1f),
                        outline = Color(0xFF8C6A3A).copy(alpha = if (f.dropped) 0.4f else 1f),
                        textColor = Color(0xFF1A1714).copy(alpha = if (f.dropped) 0.5f else 1f),
                        fontSize = 13,
                    )
                }
                if ((roll?.faces?.size ?: 0) > 12) Text("+${roll!!.faces.size - 12}", fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterVertically))
                if (roll != null && roll.modifier != 0) {
                    Text(Dice.signed(roll.modifier), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFFF2E6CE), modifier = Modifier.align(Alignment.CenterVertically).padding(start = 2.dp))
                }
            }
            if (roll != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${roll.total}",
                        fontSize = 46.sp, fontWeight = FontWeight.Bold,
                        color = when { roll.isCrit -> Crit; roll.isFumble -> Fumble; else -> MaterialTheme.colorScheme.primary },
                        modifier = Modifier.scale(pop.value),
                    )
                    Text(
                        when { roll.isCrit -> "NATURAL 20"; roll.isFumble -> "NATURAL 1"; else -> roll.expression },
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
            }
        }
        if (roll != null) Text("Tap to roll again", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun AdvantageToggle(value: Advantage, onChange: (Advantage) -> Unit) {
    Row(
        Modifier.background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(50)).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(Advantage.DISADVANTAGE to "DIS", Advantage.NORMAL to "—", Advantage.ADVANTAGE to "ADV").forEach { (a, label) ->
            val on = value == a
            val color = when (a) { Advantage.DISADVANTAGE -> Fumble; Advantage.ADVANTAGE -> Crit; else -> MaterialTheme.colorScheme.primary }
            Text(
                label, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                color = if (on) Color(0xFF1A1714) else color,
                modifier = Modifier
                    .background(if (on) color else Color.Transparent, RoundedCornerShape(50))
                    .combinedClickableCompat { onChange(a) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit) = this.combinedClickable(onClick = onClick)
