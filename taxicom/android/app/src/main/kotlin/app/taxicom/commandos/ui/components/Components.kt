package app.taxicom.commandos.ui.components

import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.taxicom.commandos.R
import app.taxicom.commandos.ui.theme.BoltGreen
import app.taxicom.commandos.ui.theme.DayVariant
import app.taxicom.commandos.ui.theme.FreeNowPink
import app.taxicom.commandos.ui.theme.NightBgDeep
import app.taxicom.commandos.ui.theme.NightBgMid
import app.taxicom.commandos.ui.theme.UberFog
import app.taxicom.commandos.ui.theme.UberInk
import app.taxicom.commandos.ui.theme.brand
import app.taxicom.commandos.ui.theme.money
import app.taxicom.commandos.ui.theme.verdictMaybe
import app.taxicom.commandos.ui.theme.verdictSkip
import app.taxicom.commandos.ui.theme.verdictTake
import app.taxicom.core.model.Verdict
import kotlin.math.max

@Composable
fun BrandMark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val night = MaterialTheme.colorScheme.background.luminance() < 0.5f
        Icon(
            painter = painterResource(if (night) R.drawable.ic_brand_mark else R.drawable.ic_brand_mark_day),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.width(40.dp).height(26.dp),
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.brand,
            letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp),
        )
    }
}

@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    val reducedMotion = Settings.Global.getFloat(
        LocalContext.current.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
    val animated by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.35f, targetValue = 0.55f,
        animationSpec = infiniteRepeatable(tween(4000), RepeatMode.Reverse),
        label = "pulse",
    )
    val pulse = if (reducedMotion) 0.45f else animated
    val bg = MaterialTheme.colorScheme.background
    val surface = MaterialTheme.colorScheme.surface
    val night = bg.luminance() < 0.5f
    val gradient = if (night) {
        listOf(bg, NightBgMid, NightBgDeep)
    } else {
        listOf(bg, surface, DayVariant)
    }
    val glow = MaterialTheme.colorScheme.primary
    Box(
        modifier.background(Brush.verticalGradient(gradient)),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = pulse * if (night) 0.16f else 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.08f),
                    radius = size.minDimension * 0.7f,
                ),
                radius = size.minDimension * 0.7f,
                center = Offset(size.width * 0.85f, size.height * 0.08f),
            )
        }
    }
}

private fun Color.luminance(): Float {
    val r = red
    val g = green
    val b = blue
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        shape = RoundedCornerShape(14.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun ChoiceChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(14.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun Kpi(label: String, value: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier.padding(4.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = accent,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun VerdictBadge(verdict: Verdict, modifier: Modifier = Modifier) {
    val label = when (verdict) {
        Verdict.TAKE -> androidx.compose.ui.res.stringResource(R.string.verdict_take)
        Verdict.MAYBE -> androidx.compose.ui.res.stringResource(R.string.verdict_maybe)
        Verdict.SKIP -> androidx.compose.ui.res.stringResource(R.string.verdict_skip)
    }
    val bg = when (verdict) {
        Verdict.TAKE -> MaterialTheme.colorScheme.primary
        Verdict.MAYBE -> MaterialTheme.colorScheme.surfaceVariant
        Verdict.SKIP -> MaterialTheme.colorScheme.error
    }
    val fg = when (verdict) {
        Verdict.TAKE -> MaterialTheme.colorScheme.onPrimary
        Verdict.MAYBE -> MaterialTheme.colorScheme.onSurface
        Verdict.SKIP -> MaterialTheme.colorScheme.onError
    }
    Text(
        label,
        modifier
            .background(bg, RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        maxLines = 1,
    )
}

@Composable
fun HourBars(values: List<Pair<Int, Double>>, modifier: Modifier = Modifier, barColor: Color = MaterialTheme.colorScheme.money) {
    val peak = max(values.maxOfOrNull { it.second } ?: 1.0, 1.0)
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        if (values.isEmpty()) return@Canvas
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, (_, v) ->
            val h = (v / peak * size.height * 0.85f).toFloat().coerceAtLeast(2f)
            val x = i * (w + gap)
            drawRoundRect(
                color = barColor.copy(alpha = 0.85f),
                topLeft = Offset(x, size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
    }
}

@Composable
fun ScoreRing(relative: Double, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val progress = ((relative + 0.5).coerceIn(0.0, 1.5) / 1.5).toFloat()
    Box(modifier.size(72.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, -90f, 360f, false, style = stroke)
            drawArc(color, -90f, 360f * progress, false, style = stroke)
        }
        Text(
            text = if (relative >= 0) "+${(relative * 100).toInt()}%" else "${(relative * 100).toInt()}%",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PlatformMark(name: String, modifier: Modifier = Modifier, tint: Color? = null) {
    val darkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (color, icon) = when (name.uppercase()) {
        "BOLT" -> BoltGreen to R.drawable.ic_platform_bolt
        "UBER" -> (if (darkSurface) UberFog else UberInk) to R.drawable.ic_platform_uber
        else -> FreeNowPink to R.drawable.ic_platform_freenow
    }
    Icon(painterResource(icon), contentDescription = null, tint = tint ?: color, modifier = modifier.size(22.dp))
}

@Composable
fun PlatformDot(name: String, modifier: Modifier = Modifier) {
    val darkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val color = when (name.uppercase()) {
        "BOLT" -> BoltGreen
        "UBER" -> if (darkSurface) UberFog else UberInk
        else -> FreeNowPink
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        PlatformMark(name)
        Spacer(Modifier.width(6.dp))
        Text(name.lowercase().replaceFirstChar { it.titlecase() }, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = { content() },
    )
}

@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun IconBadge(modifier: Modifier = Modifier.size(40.dp), content: @Composable () -> Unit) {
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

/** One row inside a group card: icon, title, and either a chevron or a custom trailing control. */
@Composable
fun MenuRow(
    title: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge { icon() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
