package app.taxicom.commandos.ui.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.taxicom.commandos.R
import app.taxicom.commandos.data.Session
import app.taxicom.commandos.data.OfferEntity
import app.taxicom.commandos.ui.components.AmbientBackground
import app.taxicom.commandos.ui.components.BrandMark
import app.taxicom.commandos.ui.components.ChoiceChip
import app.taxicom.commandos.ui.components.GroupLabel
import app.taxicom.commandos.ui.components.HourBars
import app.taxicom.commandos.ui.components.IconBadge
import app.taxicom.commandos.ui.components.MenuRow
import app.taxicom.commandos.ui.components.PlatformMark
import app.taxicom.commandos.ui.components.PrimaryButton
import app.taxicom.commandos.ui.components.SecondaryButton
import app.taxicom.commandos.ui.components.SectionCard
import app.taxicom.commandos.ui.money
import app.taxicom.commandos.ui.pct
import app.taxicom.commandos.ui.theme.money
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

enum class ReportRange { TODAY, YESTERDAY, WEEK }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    offers: List<OfferEntity>,
    session: Session?,
    onSignIn: () -> Unit,
    onSend: suspend (String, List<String>) -> Unit,
) {
    var range by remember { mutableStateOf(ReportRange.TODAY) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val ctx = LocalContext.current
    val filtered = remember(offers, range) {
        when (range) {
            ReportRange.TODAY -> offers.filter { it.localDate == today.toString() }
            ReportRange.YESTERDAY -> offers.filter { it.localDate == today.minusDays(1).toString() }
            ReportRange.WEEK -> {
                val from = today.minusDays(6).toString()
                offers.filter { it.localDate >= from }
            }
        }
    }
    val report = remember(filtered, ctx) { buildLocalReport(filtered, ctx) }

    Box(Modifier.fillMaxSize()) {
        AmbientBackground(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
            BrandMark()
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.nav_reports), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.reports_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ReportRange.TODAY to R.string.range_today,
                    ReportRange.YESTERDAY to R.string.range_yesterday,
                    ReportRange.WEEK to R.string.range_week,
                ).forEach { (r, label) ->
                    ChoiceChip(selected = range == r, onClick = { range = r; status = null }, label = stringResource(label))
                }
            }
            Spacer(Modifier.height(16.dp))
            if (report.offers == 0) {
                Text(stringResource(R.string.report_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                SectionCard {
                    SummaryRow(stringResource(R.string.income), money(report.income, report.currency), Icons.Outlined.Payments, emphasize = true)
                    SummaryRow(stringResource(R.string.profit_after_cost), money(report.profit, report.currency), Icons.Outlined.Savings)
                    SummaryRow(
                        stringResource(R.string.rate_hour),
                        report.rateHour?.let { money(it, report.currency) } ?: "—",
                        Icons.Outlined.Speed,
                    )
                    SummaryRow(
                        stringResource(R.string.per_km_label),
                        report.rateKm?.let { "%.2f zł".format(it) } ?: "—",
                        Icons.Outlined.Route,
                    )
                    SummaryRow(stringResource(R.string.acceptance), report.acceptance?.let(::pct) ?: "—", Icons.Outlined.Percent)
                }
                Spacer(Modifier.height(8.dp))
                SectionCard {
                    Text(stringResource(R.string.by_hour), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    HourBars(report.byHour)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        report.byHour.firstOrNull()?.let { Text("%02d".format(it.first), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        report.byHour.lastOrNull()?.let { Text("%02d".format(it.first), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                SectionCard {
                    Text(stringResource(R.string.platform_split), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    report.platforms.forEach { p ->
                        MenuRow(
                            title = p.name.lowercase().replaceFirstChar { it.titlecase() },
                            icon = { PlatformMark(p.name) },
                            trailing = {
                                Text(
                                    "${p.accepted}/${p.offers} · ${money(p.net, report.currency)}",
                                    color = MaterialTheme.colorScheme.money,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
                filtered.groupBy { it.localDate }.entries.sortedByDescending { it.key }.forEach { (date, rows) ->
                    GroupLabel(
                        when (date) {
                            today.toString() -> stringResource(R.string.range_today)
                            today.minusDays(1).toString() -> stringResource(R.string.range_yesterday)
                            else -> date
                        },
                    )
                    SectionCard {
                        rows.sortedByDescending { it.capturedAtMs }.take(20).forEach { OfferLine(it) }
                    }
                }
                if (report.insights.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SectionCard {
                        Text(stringResource(R.string.insights), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        report.insights.forEach {
                            Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            if (session == null) {
                Text(stringResource(R.string.send_needs_account), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                PrimaryButton(stringResource(R.string.set_sign_in), onClick = onSignIn)
            } else {
                val date = when (range) {
                    ReportRange.TODAY -> today.toString()
                    ReportRange.YESTERDAY -> today.minusDays(1).toString()
                    ReportRange.WEEK -> today.minusDays(1).toString()
                }
                PrimaryButton(stringResource(R.string.send_email)) {
                    scope.launch {
                        runCatching { onSend(date, listOf("EMAIL")) }
                        status = "sent"
                    }
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(stringResource(R.string.send_telegram)) {
                    scope.launch {
                        runCatching { onSend(date, listOf("TELEGRAM")) }
                        status = "sent"
                    }
                }
                if (status == "sent") {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.sent), color = MaterialTheme.colorScheme.money)
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, icon: ImageVector, emphasize: Boolean = false) {
    MenuRow(
        title = label,
        icon = { Icon(icon, contentDescription = null) },
        trailing = {
            Text(
                value,
                color = if (emphasize) MaterialTheme.colorScheme.money else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun OfferLine(offer: OfferEntity) {
    val taken = offer.outcome == "ACCEPTED" || offer.outcome == "COMPLETED"
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge { PlatformMark(offer.platform) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                offer.dropoffAddress ?: offer.product ?: offer.platform,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "%02d:00 · %s".format(offer.localHour, offer.platform),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            money(offer.net, offer.currency),
            color = if (taken) MaterialTheme.colorScheme.money else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

private data class LocalReport(
    val income: Double,
    val rateHour: Double?,
    val rateKm: Double?,
    val acceptance: Double?,
    val offers: Int,
    val accepted: Int,
    val byHour: List<Pair<Int, Double>>,
    val platforms: List<Plat>,
    val insights: List<String>,
    val profit: Double,
    val currency: String,
)

private data class Plat(val name: String, val offers: Int, val accepted: Int, val net: Double, val rate: Double?)

private fun buildLocalReport(offers: List<OfferEntity>, context: android.content.Context): LocalReport {
    val taken = offers.filter { it.outcome == "ACCEPTED" || it.outcome == "COMPLETED" }
    val income = taken.sumOf { it.net }
    val km = taken.sumOf { (it.pickupKm ?: 0.0) + (it.tripKm ?: 0.0) }
    val first = offers.minOfOrNull { it.capturedAtMs }
    val last = offers.maxOfOrNull { it.capturedAtMs }
    val online = if (first != null && last != null) max(20.0, (last - first) / 60_000.0 + 20) else 0.0
    val countable = offers.filter { it.outcome != "IGNORED" && !it.tags.contains("NO_PENALTY_DECLINE") }
    val byHour = offers.groupBy { it.localHour }.toSortedMap().map { (h, list) ->
        h to list.filter { it.outcome == "ACCEPTED" || it.outcome == "COMPLETED" }.sumOf { it.net }
    }
    val platforms = listOf("BOLT", "UBER", "FREENOW").mapNotNull { name ->
        val p = offers.filter { it.platform == name }
        if (p.isEmpty()) return@mapNotNull null
        val t = p.filter { it.outcome == "ACCEPTED" || it.outcome == "COMPLETED" }
        val c = p.filter { it.outcome != "IGNORED" && !it.tags.contains("NO_PENALTY_DECLINE") }
        Plat(name, p.size, t.size, t.sumOf { it.net }, if (c.isNotEmpty()) t.size.toDouble() / c.size else null)
    }
    val ignored = offers.count { it.outcome == "IGNORED" }
    val regret = taken.count { it.verdict == "SKIP" }
    val missed = offers.filter { it.verdict == "TAKE" && it.outcome in setOf("DECLINED", "EXPIRED") && !it.onTrip }
    val insights = buildList {
        byHour.maxByOrNull { it.second }?.let {
            add(context.getString(R.string.insight_best_hour, "%02d:00".format(it.first), "%.0f zł".format(it.second)))
        }
        if (missed.isNotEmpty()) {
            add(context.getString(R.string.insight_missed, missed.size, "${missed.sumOf { it.net }.roundToInt()} zł"))
        }
        if (ignored > 0) add(context.getString(R.string.insight_ignored, ignored))
        if (regret > 0) add(context.getString(R.string.insight_regret, regret))
    }
    val cost = 0.55 * km
    return LocalReport(
        income = income,
        rateHour = if (online > 0) income / online * 60 else null,
        rateKm = if (km > 0) income / km else null,
        acceptance = if (countable.isNotEmpty()) countable.count { it.outcome == "ACCEPTED" || it.outcome == "COMPLETED" }.toDouble() / countable.size else null,
        offers = offers.size,
        accepted = taken.size,
        byHour = byHour,
        platforms = platforms,
        insights = insights,
        profit = income - cost,
        currency = offers.firstOrNull()?.currency ?: "PLN",
    )
}
