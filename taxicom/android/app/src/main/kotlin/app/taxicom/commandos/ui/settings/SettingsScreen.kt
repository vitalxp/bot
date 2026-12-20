package app.taxicom.commandos.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.taxicom.commandos.BuildConfig
import app.taxicom.commandos.R
import app.taxicom.commandos.data.AppLanguage
import app.taxicom.commandos.data.AppPrefs
import app.taxicom.commandos.data.Session
import app.taxicom.commandos.ui.components.AmbientBackground
import app.taxicom.commandos.ui.components.BrandMark
import app.taxicom.commandos.ui.components.ChoiceChip
import app.taxicom.commandos.ui.components.GroupLabel
import app.taxicom.commandos.ui.components.IconBadge
import app.taxicom.commandos.ui.components.MenuRow
import app.taxicom.commandos.ui.components.PrimaryButton
import app.taxicom.commandos.ui.components.SectionCard
import app.taxicom.commandos.ui.permissions.PermissionList
import app.taxicom.commandos.ui.theme.ThemeAccent
import app.taxicom.commandos.ui.theme.ThemeMode
import app.taxicom.commandos.ui.theme.money
import app.taxicom.core.scoring.CashPolicy
import app.taxicom.core.scoring.DecisionMode
import app.taxicom.core.scoring.ScoringSettings
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SettingsPage {
    Hub,
    Permissions,
    Scoring,
    Night,
    Fees,
    Decisions,
    Acceptance,
    Appearance,
    Voice,
    Reports,
    Account,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: AppPrefs,
    session: Session?,
    onUpdate: suspend ((ScoringSettings) -> ScoringSettings) -> Unit,
    onTts: suspend (Boolean) -> Unit,
    onWheel: suspend (Boolean) -> Unit,
    onThemeMode: suspend (ThemeMode) -> Unit,
    onThemeAccent: suspend (ThemeAccent) -> Unit,
    onLanguage: suspend (AppLanguage) -> Unit,
    onLinkTelegram: suspend () -> String?,
    onSignIn: () -> Unit,
    onSignOut: suspend () -> Unit,
    onDelete: suspend () -> Unit,
) {
    var pageName by rememberSaveable { mutableStateOf(SettingsPage.Hub.name) }
    val page = SettingsPage.valueOf(pageName)
    var deleteOpen by remember { mutableStateOf(false) }
    var tgLink by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val s = prefs.scoring

    BackHandler(enabled = page != SettingsPage.Hub) { pageName = SettingsPage.Hub.name }

    Box(Modifier.fillMaxSize()) {
        AmbientBackground(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
            if (page == SettingsPage.Hub) {
                BrandMark()
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                GroupLabel(stringResource(R.string.set_group_shift))
                SectionCard {
                    MenuRow(stringResource(R.string.set_permissions), { Icon(Icons.Outlined.Security, null) }) {
                        pageName = SettingsPage.Permissions.name
                    }
                    MenuRow(
                        stringResource(R.string.set_tts),
                        { Icon(Icons.Outlined.GraphicEq, null) },
                        trailing = { Switch(prefs.ttsEnabled, onCheckedChange = { scope.launch { onTts(it) } }) },
                    )
                    MenuRow(
                        stringResource(R.string.set_brief_night),
                        { Icon(Icons.Outlined.Nightlight, null) },
                        trailing = {
                            Switch(s.nightBriefTts, onCheckedChange = { on ->
                                scope.launch { onUpdate { c -> c.copy(nightBriefTts = on) } }
                            })
                        },
                    )
                    MenuRow(
                        stringResource(R.string.set_wheel),
                        { Icon(Icons.Outlined.Speed, null) },
                        trailing = { Switch(prefs.wheelEnabled, onCheckedChange = { scope.launch { onWheel(it) } }) },
                    )
                }
                GroupLabel(stringResource(R.string.set_group_score))
                SectionCard {
                    MenuRow(stringResource(R.string.set_scoring), { Icon(Icons.Outlined.Tune, null) }) {
                        pageName = SettingsPage.Scoring.name
                    }
                    MenuRow(stringResource(R.string.set_night), { Icon(Icons.Outlined.DarkMode, null) }) {
                        pageName = SettingsPage.Night.name
                    }
                    MenuRow(stringResource(R.string.set_fees), { Icon(Icons.Outlined.Payments, null) }) {
                        pageName = SettingsPage.Fees.name
                    }
                    MenuRow(stringResource(R.string.set_decisions), { Icon(Icons.Outlined.CheckCircle, null) }) {
                        pageName = SettingsPage.Decisions.name
                    }
                    MenuRow(stringResource(R.string.set_acceptance), { Icon(Icons.Outlined.Percent, null) }) {
                        pageName = SettingsPage.Acceptance.name
                    }
                }
                GroupLabel(stringResource(R.string.set_group_look))
                SectionCard {
                    MenuRow(stringResource(R.string.set_appearance), { Icon(Icons.Outlined.Palette, null) }) {
                        pageName = SettingsPage.Appearance.name
                    }
                }
                GroupLabel(stringResource(R.string.set_group_account))
                SectionCard {
                    MenuRow(stringResource(R.string.set_reports), { Icon(Icons.Outlined.Summarize, null) }) {
                        pageName = SettingsPage.Reports.name
                    }
                    MenuRow(stringResource(R.string.set_account), { Icon(Icons.Outlined.Person, null) }) {
                        pageName = SettingsPage.Account.name
                    }
                }
            } else {
                PageHeader(titleFor(page)) { pageName = SettingsPage.Hub.name }
                Spacer(Modifier.height(8.dp))
                SectionCard {
                    when (page) {
                        SettingsPage.Hub -> Unit
                        SettingsPage.Permissions -> {
                            Text(
                                stringResource(R.string.set_permissions_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            PermissionList()
                        }
                        SettingsPage.Scoring -> ScoringPage(s) { block -> scope.launch { onUpdate(block) } }
                        SettingsPage.Night -> NightPage(s) { block -> scope.launch { onUpdate(block) } }
                        SettingsPage.Fees -> FeesPage(s) { block -> scope.launch { onUpdate(block) } }
                        SettingsPage.Decisions -> DecisionsPage(s) { block -> scope.launch { onUpdate(block) } }
                        SettingsPage.Acceptance -> AcceptancePage(s) { block -> scope.launch { onUpdate(block) } }
                        SettingsPage.Appearance -> AppearancePage(prefs, onLanguage, onThemeMode, onThemeAccent)
                        SettingsPage.Voice -> VoicePage(prefs, s, onTts, onWheel) { block -> scope.launch { onUpdate(block) } }
                        SettingsPage.Reports -> ReportsPage(session, onSignIn) {
                            scope.launch {
                                tgLink = onLinkTelegram()
                                tgLink?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
                            }
                        }
                        SettingsPage.Account -> AccountPage(session, onSignIn, { scope.launch { onSignOut() } }, { deleteOpen = true })
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(stringResource(R.string.set_delete_account)) },
            text = { Text(stringResource(R.string.set_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = { deleteOpen = false; scope.launch { onDelete() } }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteOpen = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun titleFor(page: SettingsPage): String = when (page) {
    SettingsPage.Hub -> stringResource(R.string.nav_settings)
    SettingsPage.Permissions -> stringResource(R.string.set_permissions)
    SettingsPage.Scoring -> stringResource(R.string.set_scoring)
    SettingsPage.Night -> stringResource(R.string.set_night)
    SettingsPage.Fees -> stringResource(R.string.set_fees)
    SettingsPage.Decisions -> stringResource(R.string.set_decisions)
    SettingsPage.Acceptance -> stringResource(R.string.set_acceptance)
    SettingsPage.Appearance -> stringResource(R.string.set_appearance)
    SettingsPage.Voice -> stringResource(R.string.set_voice)
    SettingsPage.Reports -> stringResource(R.string.set_reports)
    SettingsPage.Account -> stringResource(R.string.set_account)
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScoringPage(s: ScoringSettings, update: ((ScoringSettings) -> ScoringSettings) -> Unit) {
    SliderRow(stringResource(R.string.set_long_trip_km), s.longTripKm.toFloat(), 10f..100f, "%.0f km") {
        update { c -> c.copy(longTripKm = it.toDouble()) }
    }
    SliderRow(stringResource(R.string.set_cost_km), s.costPerKm.toFloat(), 0.1f..3f, "%.2f zł") {
        update { c -> c.copy(costPerKm = it.toDouble()) }
    }
    SliderRow(stringResource(R.string.set_alpha), s.alpha.toFloat(), 0f..1f, "%.2f") {
        update { c -> c.copy(alpha = it.toDouble()) }
    }
    FieldHint(stringResource(R.string.set_alpha_hint))
    SliderRow(stringResource(R.string.set_max_pickup), s.maxPickupMin.toFloat(), 5f..60f, "%.0f min") {
        update { c -> c.copy(maxPickupMin = it.roundToInt()) }
    }
    SliderRow(stringResource(R.string.set_min_rating), s.minRiderRating.toFloat(), 4f..5f, "%.1f") {
        update { c -> c.copy(minRiderRating = it.toDouble()) }
    }
    Text(stringResource(R.string.set_cash), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            CashPolicy.NEUTRAL to R.string.cash_neutral,
            CashPolicy.PENALTY_10 to R.string.cash_penalty,
            CashPolicy.NEVER to R.string.cash_never,
        ).forEach { (p, label) ->
            ChoiceChip(selected = s.cashPolicy == p, label = stringResource(label), onClick = {
                update { c -> c.copy(cashPolicy = p) }
            })
        }
    }
}

@Composable
private fun NightPage(s: ScoringSettings, update: ((ScoringSettings) -> ScoringSettings) -> Unit) {
    Text(
        stringResource(R.string.set_night_hours) + ": %02d:00–%02d:00".format(s.nightStartMin / 60, s.nightEndMin / 60),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    SliderRow(stringResource(R.string.set_night_rating), s.nightMinRiderRating.toFloat(), 4f..5f, "%.1f") {
        update { c -> c.copy(nightMinRiderRating = it.toDouble()) }
    }
    SliderRow(stringResource(R.string.set_night_pmax), s.nightPMax.toFloat(), 0.2f..0.7f, "%.2f") {
        update { c -> c.copy(nightPMax = it.toDouble()) }
    }
    FieldHint(stringResource(R.string.set_night_pmax_hint))
}

@Composable
private fun FeesPage(s: ScoringSettings, update: ((ScoringSettings) -> ScoringSettings) -> Unit) {
    SwitchRow(stringResource(R.string.set_uber_price_is_net), s.uberPriceIsNet) {
        update { c -> c.copy(uberPriceIsNet = it) }
    }
    Text(
        stringResource(R.string.set_uber_price_is_net_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (!s.uberPriceIsNet) {
        SliderRow(stringResource(R.string.set_uber_fee), s.uberFeePct.toFloat(), 10f..40f, "%.0f %%") {
            update { c -> c.copy(uberFeePct = it.toDouble()) }
        }
        SwitchRow(stringResource(R.string.set_uber_vat), s.uberFeeVat) {
            update { c -> c.copy(uberFeeVat = it) }
        }
    }
    SliderRow(stringResource(R.string.set_freenow_fee), s.freenowFeePct.toFloat(), 0f..35f, "%.0f %%") {
        update { c -> c.copy(freenowFeePct = it.toDouble()) }
    }
    SliderRow(stringResource(R.string.set_fleet_fee), s.fleetFeePct.toFloat(), 0f..30f, "%.0f %%") {
        update { c -> c.copy(fleetFeePct = it.toDouble()) }
    }
}

@Composable
private fun DecisionsPage(s: ScoringSettings, update: ((ScoringSettings) -> ScoringSettings) -> Unit) {
    SwitchRow(stringResource(R.string.set_mode_auto), s.decisionMode == DecisionMode.AUTO) {
        update { c -> c.copy(decisionMode = if (it) DecisionMode.AUTO else DecisionMode.ADVISOR) }
    }
    Text(stringResource(R.string.set_mode_auto_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SliderRow(stringResource(R.string.set_auto_ratio), s.autoMinScoreRatio.toFloat(), 1f..1.5f, "%.2f × E*") {
        update { c -> c.copy(autoMinScoreRatio = it.toDouble()) }
    }
    FieldHint(stringResource(R.string.set_auto_ratio_hint))
    SliderRow(stringResource(R.string.set_veto), s.autoVetoMs / 1000f, 1f..4f, "%.0f s") {
        update { c -> c.copy(autoVetoMs = (it * 1000).toLong()) }
    }
    SliderRow(stringResource(R.string.set_max_consecutive), s.autoMaxConsecutive.toFloat(), 1f..10f, "%.0f") {
        update { c -> c.copy(autoMaxConsecutive = it.roundToInt()) }
    }
}

@Composable
private fun AcceptancePage(s: ScoringSettings, update: ((ScoringSettings) -> ScoringSettings) -> Unit) {
    Text(
        stringResource(R.string.set_acceptance_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SliderRow(stringResource(R.string.set_protect_below), s.protectAcceptanceBelow.toFloat() * 100f, 40f..70f, "%.0f %%") {
        update { c -> c.copy(protectAcceptanceBelow = it.toDouble() / 100.0) }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.set_bonus_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SliderRow(stringResource(R.string.set_bonus_per_trip), s.bonusPlusPerTrip.toFloat(), 0f..20f, "%.0f zł") {
        update { c -> c.copy(bonusPlusPerTrip = it.toDouble()) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage(
    prefs: AppPrefs,
    onLanguage: suspend (AppLanguage) -> Unit,
    onThemeMode: suspend (ThemeMode) -> Unit,
    onThemeAccent: suspend (ThemeAccent) -> Unit,
) {
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.set_language), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    Text(
        stringResource(R.string.set_language_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            AppLanguage.SYSTEM to R.string.lang_system,
            AppLanguage.EN to R.string.lang_en,
            AppLanguage.RU to R.string.lang_ru,
            AppLanguage.PL to R.string.lang_pl,
        ).forEach { (lang, label) ->
            ChoiceChip(
                selected = prefs.language == lang,
                onClick = { scope.launch { onLanguage(lang) } },
                label = stringResource(label),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.set_theme_mode), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            ThemeMode.SYSTEM to R.string.theme_system,
            ThemeMode.DARK to R.string.theme_dark,
            ThemeMode.LIGHT to R.string.theme_light,
        ).forEach { (mode, label) ->
            ChoiceChip(
                selected = prefs.themeMode == mode,
                onClick = { scope.launch { onThemeMode(mode) } },
                label = stringResource(label),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.set_theme_accent), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            ThemeAccent.TEAL to R.string.accent_teal,
            ThemeAccent.AMBER to R.string.accent_amber,
            ThemeAccent.HIGH_CONTRAST to R.string.accent_contrast,
        ).forEach { (accent, label) ->
            ChoiceChip(
                selected = prefs.themeAccent == accent,
                onClick = { scope.launch { onThemeAccent(accent) } },
                label = stringResource(label),
            )
        }
    }
}

@Composable
private fun VoicePage(
    prefs: AppPrefs,
    s: ScoringSettings,
    onTts: suspend (Boolean) -> Unit,
    onWheel: suspend (Boolean) -> Unit,
    update: ((ScoringSettings) -> ScoringSettings) -> Unit,
) {
    val scope = rememberCoroutineScope()
    SwitchRow(stringResource(R.string.set_tts), prefs.ttsEnabled) { scope.launch { onTts(it) } }
    SwitchRow(stringResource(R.string.set_brief_night), s.nightBriefTts) {
        update { c -> c.copy(nightBriefTts = it) }
    }
    SwitchRow(stringResource(R.string.set_wheel), prefs.wheelEnabled) { scope.launch { onWheel(it) } }
}

@Composable
private fun ReportsPage(session: Session?, onSignIn: () -> Unit, onLinkTelegram: () -> Unit) {
    if (session == null) {
        PrimaryButton(stringResource(R.string.set_sign_in), onClick = onSignIn)
    } else {
        Text(session.email, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.money)
        Spacer(Modifier.height(8.dp))
        PrimaryButton(stringResource(R.string.set_link_telegram), onClick = onLinkTelegram)
    }
}

@Composable
private fun AccountPage(session: Session?, onSignIn: () -> Unit, onSignOut: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        IconBadge(Modifier.size(72.dp)) {
            Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            session?.email ?: stringResource(R.string.set_sign_in),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(Modifier.height(8.dp))
    if (session == null) {
        MenuRow(stringResource(R.string.set_sign_in), { Icon(Icons.Outlined.Person, null) }, onClick = onSignIn)
    } else {
        MenuRow(stringResource(R.string.set_sign_out), { Icon(Icons.Outlined.Person, null) }, onClick = onSignOut)
        MenuRow(
            stringResource(R.string.set_delete_account),
            { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
            titleColor = MaterialTheme.colorScheme.error,
            onClick = onDelete,
        )
    }
    MenuRow(stringResource(R.string.set_privacy), { Icon(Icons.Outlined.Security, null) }) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://taxicom.app/privacy")))
    }
    Text(
        stringResource(R.string.set_version, BuildConfig.VERSION_NAME),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun FieldHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String, onChange: (Float) -> Unit) {
    var local by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(format.format(local), color = MaterialTheme.colorScheme.money, style = MaterialTheme.typography.labelLarge)
        }
        Slider(value = local, onValueChange = { local = it }, onValueChangeFinished = { onChange(local) }, valueRange = range)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
