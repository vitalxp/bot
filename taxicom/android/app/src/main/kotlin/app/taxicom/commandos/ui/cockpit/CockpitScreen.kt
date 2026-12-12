package app.taxicom.commandos.ui.cockpit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taxicom.commandos.R
import app.taxicom.commandos.data.OfferEntity
import app.taxicom.commandos.decision.Action
import app.taxicom.commandos.decision.DecidedBy
import app.taxicom.commandos.decision.LiveOffer
import app.taxicom.commandos.decision.OfferPipeline
import app.taxicom.commandos.ui.components.AmbientBackground
import app.taxicom.commandos.ui.components.BrandMark
import app.taxicom.commandos.ui.components.IconBadge
import app.taxicom.commandos.ui.components.Kpi
import app.taxicom.commandos.ui.components.PlatformMark
import app.taxicom.commandos.ui.components.SectionCard
import app.taxicom.commandos.ui.money
import app.taxicom.commandos.ui.pct
import app.taxicom.commandos.ui.theme.brand
import app.taxicom.commandos.ui.theme.money
import app.taxicom.core.model.Verdict
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

data class DaySummary(
    val income: Double,
    val rateHour: Double?,
    val accepted: Int,
    val offers: Int,
    val acceptance: Double?,
    val currency: String,
)

@Composable
fun CockpitScreen(
    pipeline: OfferPipeline,
    todayOffers: List<OfferEntity>,
    wheelEnabled: Boolean,
    onOpenSettings: () -> Unit,
    onStartShift: () -> Unit,
    onStopShift: () -> Unit,
) {
    val live by pipeline.live.collectAsStateWithLifecycle()
    val shift by pipeline.shift.collectAsStateWithLifecycle()
    val lambda by pipeline.offersPerHour.collectAsStateWithLifecycle()
    val rates by pipeline.acceptanceRates.collectAsStateWithLifecycle()
    val summary = remember(todayOffers) { summarize(todayOffers) }
    var sampleIdx by remember { mutableIntStateOf(0) }

    Box(Modifier.fillMaxSize()) {
        AmbientBackground(Modifier.fillMaxSize())
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(Modifier.weight(1f))
                    if (shift.active) {
                        val elapsed = ((System.currentTimeMillis() - (shift.startedAtMs ?: 0)) / 60_000).toInt()
                        Text(
                            stringResource(R.string.shift_on, "%d:%02d".format(elapsed / 60, elapsed % 60)),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            item {
                AnimatedContent(live, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "live") { current ->
                    if (current != null) LiveCard(current, pipeline, wheelEnabled)
                    else WaitingCard(shift.active, lambda, summary.rateHour, wheelEnabled, onOpenSettings)
                }
            }
            item {
                SectionCard {
                    Text(stringResource(R.string.today), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Kpi(stringResource(R.string.income), money(summary.income, summary.currency), Modifier.weight(1f), accent = MaterialTheme.colorScheme.money)
                        Kpi(stringResource(R.string.rate_hour), summary.rateHour?.let { money(it, summary.currency) } ?: "—", Modifier.weight(1f))
                        Kpi(stringResource(R.string.accepted_of), "${summary.accepted}/${summary.offers}", Modifier.weight(1f))
                        Kpi(stringResource(R.string.acceptance), summary.acceptance?.let(::pct) ?: "—", Modifier.weight(1f))
                    }
                    if (rates.any { it.value != null }) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            rates.forEach { (p, r) ->
                                if (r != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        PlatformMark(p.name, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(4.dp))
                                        Text(pct(r), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(stringResource(R.string.recent_offers), style = MaterialTheme.typography.titleMedium)
            }
            if (todayOffers.isEmpty()) {
                item {
                    Text(stringResource(R.string.no_offers_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                item {
                    SectionCard {
                        todayOffers.take(20).forEach { OfferRow(it) }
                    }
                }
            }
            item { Spacer(Modifier.height(200.dp)) }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            if (!shift.active) {
                TextButton(onClick = {
                    pipeline.injectSample(sampleIdx)
                    sampleIdx++
                }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.try_sample), color = MaterialTheme.colorScheme.primary)
                }
            }
            FloatingActionButton(
                onClick = { if (shift.active) onStopShift() else onStartShift() },
                containerColor = if (shift.active) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary,
                contentColor = if (shift.active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (shift.active) Icons.Filled.Stop else Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(if (shift.active) R.string.shift_stop else R.string.shift_start),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun WaitingCard(
    active: Boolean,
    lambda: Double,
    typical: Double?,
    wheelEnabled: Boolean,
    onOpenSettings: () -> Unit,
) {
    SectionCard {
        Text(stringResource(R.string.waiting_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            if (active) stringResource(
                R.string.waiting_body, lambda,
                typical?.let { money(it) } ?: "—",
            ) else stringResource(R.string.waiting_off),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (active) {
            Spacer(Modifier.height(12.dp))
            if (wheelEnabled) {
                WheelKeys()
            } else {
                Text(
                    stringResource(R.string.wheel_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.wheel_open_settings), color = MaterialTheme.colorScheme.brand)
                }
            }
        }
    }
}

@Composable
private fun WheelKeys() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top,
    ) {
        WheelKey(Icons.Filled.SkipPrevious, stringResource(R.string.wheel_decline))
        WheelKey(Icons.Filled.PlayArrow, stringResource(R.string.wheel_repeat))
        WheelKey(Icons.Filled.SkipNext, stringResource(R.string.wheel_accept))
    }
}

@Composable
private fun WheelKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 76.dp, height = 52.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LiveCard(live: LiveOffer, pipeline: OfferPipeline, wheelEnabled: Boolean) {
    val o = live.offer
    val s = live.score
    var remaining by remember(live.autoDeadlineMs) { mutableIntStateOf(0) }
    LaunchedEffect(live.autoDeadlineMs) {
        val deadline = live.autoDeadlineMs ?: return@LaunchedEffect
        while (true) {
            val left = ((deadline - System.currentTimeMillis()) / 1000).toInt()
            remaining = max(0, left)
            if (left <= 0) break
            delay(200)
        }
    }
    val tripKm = o.trip?.km ?: 0.0
    val perKm = if (tripKm > 0) s.net / tripKm else s.rKm
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.offer_from, o.platform.displayName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (s.isNight) {
                Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(money(o.price, o.currency), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(
            if (kotlin.math.abs(s.net - o.price) > 0.05) {
                stringResource(R.string.expected_net) + " " + money(s.net, o.currency)
            } else {
                stringResource(R.string.expected_net)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        MoodPlate(s.verdict)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPlate(stringResource(R.string.metric_per_km), money(perKm, o.currency), Modifier.weight(1f))
            MetricPlate(stringResource(R.string.metric_per_hour), money(s.rH, o.currency), Modifier.weight(1f))
        }
        val riderName = o.riderName
        val riderRating = o.riderRating
        if (riderName != null || riderRating != null || o.pickup != null || o.trip != null) {
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                val rider = riderLine(riderName, riderRating)
                if (rider.isNotEmpty()) {
                    Text(
                        rider,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                o.pickup?.let { leg ->
                    Text(
                        stringResource(R.string.km_to_pickup, kmText(leg.km)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    leg.address?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                o.trip?.let { leg ->
                    Text(
                        stringResource(R.string.km_trip, kmText(leg.km)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    leg.address?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (s.isLong && s.returnKm != null) {
                    Text(
                        stringResource(R.string.loop_km, "${s.totalKm}"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (remaining > 0) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.auto_countdown, remaining), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DecisionBtn(
                stringResource(R.string.action_accept),
                filled = true,
                Modifier.weight(1f),
                icon = if (wheelEnabled) Icons.Filled.SkipNext else null,
            ) {
                pipeline.decide(Action.ACCEPT, DecidedBy.DRIVER)
            }
            DecisionBtn(
                stringResource(if (live.onTripAtOffer) R.string.action_ignore else R.string.action_decline),
                filled = false,
                Modifier.weight(1f),
                icon = if (wheelEnabled) Icons.Filled.SkipPrevious else null,
            ) { pipeline.decide(if (live.onTripAtOffer) Action.IGNORE else Action.DECLINE, DecidedBy.DRIVER) }
        }
    }
}

/** Bolt shows “Malwina • 5.0”, Uber shows “4,95” with no name. */
private fun riderLine(name: String?, rating: Double?): String {
    val ratingText = rating?.let { value ->
        val tenths = (value * 10).roundToInt() / 10.0
        val pattern = if (kotlin.math.abs(value - tenths) < 0.001) "%.1f" else "%.2f"
        String.format(java.util.Locale.getDefault(), pattern, value)
    }
    return listOfNotNull(name?.takeIf { it.isNotBlank() }, ratingText).joinToString(" · ")
}

@Composable
private fun MoodPlate(verdict: Verdict, modifier: Modifier = Modifier) {
    val tint = when (verdict) {
        Verdict.TAKE -> MaterialTheme.colorScheme.primary
        Verdict.MAYBE -> MaterialTheme.colorScheme.money
        Verdict.SKIP -> MaterialTheme.colorScheme.error
    }
    val label = when (verdict) {
        Verdict.TAKE -> stringResource(R.string.verdict_take)
        Verdict.MAYBE -> stringResource(R.string.verdict_maybe)
        Verdict.SKIP -> stringResource(R.string.verdict_skip)
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .background(tint.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CockpitFace(verdict, tint, Modifier.size(width = 128.dp, height = 80.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.headlineMedium,
            color = tint,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Logo gauge: same arc blocks and needle. The face sits in the hub and the needle points at 10, 12, or 2. */
@Composable
private fun CockpitFace(
    verdict: Verdict,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val aim = when (verdict) {
        Verdict.SKIP -> -150f
        Verdict.MAYBE -> -90f
        Verdict.TAKE -> -30f
    }
    val night = MaterialTheme.colorScheme.background.red < 0.5f
    val needleColor = if (night) Color(0xFFFFB800) else Color(0xFFE08E00)
    val ink = Color(0xFF1A1200)
    Canvas(modifier) {
        val minX = 8f
        val maxX = 88f
        val minY = 12f
        val maxY = 59f
        val scale = minOf(size.width / (maxX - minX), size.height / (maxY - minY))
        val ox = (size.width - (maxX - minX) * scale) / 2f - minX * scale
        val oy = (size.height - (maxY - minY) * scale) / 2f - minY * scale
        fun map(x: Float, y: Float) = Offset(ox + x * scale, oy + y * scale)
        fun poly(points: FloatArray) = Path().apply {
            moveTo(ox + points[0] * scale, oy + points[1] * scale)
            var i = 2
            while (i < points.size) {
                lineTo(ox + points[i] * scale, oy + points[i + 1] * scale)
                i += 2
            }
            close()
        }
        logoArcs.forEach { drawPath(poly(it), tint) }
        val hubX = 48f
        val hubY = 52f
        val native = Math.toDegrees(atan2((25.95 - hubY).toDouble(), (69.85 - hubX).toDouble())).toFloat()
        val turn = ((aim - native) * PI / 180.0)
        val c = cos(turn).toFloat()
        val s = sin(turn).toFloat()
        fun spin(x: Float, y: Float): Offset {
            val dx = x - hubX
            val dy = y - hubY
            return map(hubX + c * dx - s * dy, hubY + s * dx + c * dy)
        }
        drawPath(
            Path().apply {
                val a = spin(69.85f, 25.95f)
                val b = spin(53.67f, 50.23f)
                val d = spin(48.76f, 46.11f)
                moveTo(a.x, a.y)
                lineTo(b.x, b.y)
                lineTo(d.x, d.y)
                close()
            },
            needleColor,
        )
        val hub = map(hubX, hubY)
        val faceR = 8.4f * scale
        drawCircle(needleColor, faceR, hub)
        val eyeR = faceR * 0.14f
        val eyeY = hub.y - faceR * 0.08f
        val eyeX = faceR * 0.34f
        drawCircle(ink, eyeR, Offset(hub.x - eyeX, eyeY))
        drawCircle(ink, eyeR, Offset(hub.x + eyeX, eyeY))
        val mouthR = faceR * 0.38f
        val mouth = Stroke(width = faceR * 0.16f, cap = StrokeCap.Round)
        when (verdict) {
            Verdict.SKIP -> drawArc(
                color = ink,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(hub.x - mouthR, hub.y + faceR * 0.02f),
                size = Size(mouthR * 2f, mouthR * 1.1f),
                style = mouth,
            )
            Verdict.TAKE -> drawArc(
                color = ink,
                startAngle = 20f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(hub.x - mouthR, hub.y - faceR * 0.08f),
                size = Size(mouthR * 2f, mouthR * 1.1f),
                style = mouth,
            )
            Verdict.MAYBE -> drawLine(
                color = ink,
                start = Offset(hub.x - mouthR, hub.y + faceR * 0.22f),
                end = Offset(hub.x + mouthR, hub.y + faceR * 0.22f),
                strokeWidth = faceR * 0.16f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private val logoArcs = listOf(
    floatArrayOf(8f, 52f, 8.12f, 48.90f, 8.48f, 45.82f, 9.08f, 42.78f, 9.91f, 39.79f, 10.97f, 36.87f, 12.25f, 34.05f, 23.87f, 39.88f, 23.01f, 41.79f, 22.29f, 43.76f, 21.73f, 45.77f, 21.32f, 47.83f, 21.08f, 49.91f, 21f, 52f),
    floatArrayOf(13.59f, 31.60f, 15.28f, 28.99f, 17.16f, 26.53f, 19.23f, 24.21f, 21.47f, 22.07f, 23.87f, 20.10f, 26.41f, 18.33f, 33.43f, 29.27f, 31.71f, 30.47f, 30.09f, 31.80f, 28.58f, 33.24f, 27.18f, 34.81f, 25.91f, 36.47f, 24.78f, 38.23f),
    floatArrayOf(28.81f, 16.90f, 31.59f, 15.52f, 34.47f, 14.36f, 37.42f, 13.42f, 40.44f, 12.72f, 43.51f, 12.25f, 46.60f, 12.02f, 47.06f, 25.02f, 44.97f, 25.17f, 42.90f, 25.49f, 40.86f, 25.96f, 38.86f, 26.59f, 36.92f, 27.38f, 35.05f, 28.31f),
    floatArrayOf(49.40f, 12.02f, 52.49f, 12.25f, 55.56f, 12.72f, 58.58f, 13.42f, 61.53f, 14.36f, 64.41f, 15.52f, 67.19f, 16.90f, 60.95f, 28.31f, 59.08f, 27.38f, 57.14f, 26.59f, 55.14f, 25.96f, 53.10f, 25.49f, 51.03f, 25.17f, 48.94f, 25.02f),
    floatArrayOf(69.59f, 18.33f, 72.13f, 20.10f, 74.53f, 22.07f, 76.77f, 24.21f, 78.84f, 26.53f, 80.72f, 28.99f, 82.41f, 31.60f, 71.22f, 38.23f, 70.09f, 36.47f, 68.82f, 34.81f, 67.42f, 33.24f, 65.91f, 31.80f, 64.29f, 30.47f, 62.57f, 29.27f),
    floatArrayOf(83.75f, 34.05f, 85.03f, 36.87f, 86.09f, 39.79f, 86.92f, 42.78f, 87.52f, 45.82f, 87.88f, 48.90f, 88f, 52f, 75f, 52f, 74.92f, 49.91f, 74.68f, 47.83f, 74.27f, 45.77f, 73.71f, 43.76f, 72.99f, 41.79f, 72.13f, 39.88f),
)

@Composable
private fun MetricPlate(label: String, value: String, modifier: Modifier = Modifier, emphasize: Boolean = false) {
    Column(
        modifier
            .heightIn(min = 64.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = if (emphasize) MaterialTheme.colorScheme.money else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun kmText(km: Double): String =
    if (kotlin.math.abs(km - km.roundToInt()) < 0.05) "${km.roundToInt()} km" else "%.1f km".format(km)

@Composable
private fun DecisionBtn(
    label: String,
    filled: Boolean,
    modifier: Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val content: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (filled) {
        Button(
            onClick = onClick,
            modifier = modifier.heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            shape = RoundedCornerShape(14.dp),
            content = { content() },
        )
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.heightIn(min = 52.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            shape = RoundedCornerShape(14.dp),
            content = { content() },
        )
    }
}

@Composable
private fun OfferRow(o: OfferEntity) {
    val taken = o.outcome == "ACCEPTED" || o.outcome == "COMPLETED"
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge { PlatformMark(o.platform, tint = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                o.dropoffAddress ?: o.product ?: o.platform,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${verdictLabel(o.verdict)} · ${outcomeLabel(o.outcome)} · %02d:00".format(o.localHour),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            money(o.net, o.currency),
            color = if (taken) MaterialTheme.colorScheme.money else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
    }
}

@Composable
private fun verdictLabel(verdict: String): String = stringResource(
    when (verdict) {
        "TAKE" -> R.string.verdict_take
        "MAYBE" -> R.string.verdict_maybe
        "SKIP" -> R.string.verdict_skip
        else -> R.string.outcome_pending
    },
)

@Composable
private fun outcomeLabel(o: String): String = stringResource(
    when (o) {
        "ACCEPTED", "COMPLETED" -> R.string.outcome_accepted
        "DECLINED" -> R.string.outcome_declined
        "IGNORED" -> R.string.outcome_ignored
        "EXPIRED" -> R.string.outcome_expired
        else -> R.string.outcome_pending
    },
)

private fun summarize(offers: List<OfferEntity>): DaySummary {
    val taken = offers.filter { it.outcome == "ACCEPTED" || it.outcome == "COMPLETED" }
    val income = taken.sumOf { it.net }
    val countable = offers.filter { it.outcome != "IGNORED" && !it.tags.contains("NO_PENALTY_DECLINE") }
    val first = offers.minOfOrNull { it.capturedAtMs }
    val last = offers.maxOfOrNull { it.capturedAtMs }
    val onlineMin = if (first != null && last != null) max(20.0, (last - first) / 60_000.0 + 20) else 0.0
    return DaySummary(
        income = income,
        rateHour = if (onlineMin > 0) income / onlineMin * 60 else null,
        accepted = taken.size,
        offers = offers.size,
        acceptance = if (countable.isNotEmpty()) {
            countable.count { it.outcome == "ACCEPTED" || it.outcome == "COMPLETED" }.toDouble() / countable.size
        } else null,
        currency = offers.firstOrNull()?.currency ?: "PLN",
    )
}
