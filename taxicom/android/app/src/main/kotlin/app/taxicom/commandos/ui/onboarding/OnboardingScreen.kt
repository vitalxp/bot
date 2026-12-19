package app.taxicom.commandos.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tablet
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.taxicom.commandos.R
import app.taxicom.commandos.ui.components.AmbientBackground
import app.taxicom.commandos.ui.components.BrandMark
import app.taxicom.commandos.ui.components.PrimaryButton
import app.taxicom.commandos.ui.components.SecondaryButton
import app.taxicom.commandos.ui.layout.readableWidth
import app.taxicom.commandos.ui.layout.safeScreenPadding
import app.taxicom.commandos.ui.permissions.PermissionList
import app.taxicom.commandos.ui.theme.brand
import app.taxicom.core.model.DeviceRole
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    onRole: suspend (DeviceRole) -> Unit,
    onDone: suspend () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var role by remember { mutableStateOf(DeviceRole.BOTH) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        AmbientBackground(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .readableWidth()
                    .safeScreenPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                BrandMark()
                Spacer(Modifier.height(16.dp))
                when (step) {
                    0 -> WelcomeStep { step = 1 }
                    1 -> RoleStep(role, { role = it }, onBack = { step = 0 }) {
                        scope.launch { onRole(role); step = 2 }
                    }
                    2 -> PermissionsStep(
                        onBack = { step = 1 },
                        onNext = { scope.launch { onDone() } },
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.brand)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.onb_welcome_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(24.dp))
            listOf(
                Icons.Outlined.Speed to R.string.onb_welcome_1,
                Icons.Outlined.Bluetooth to R.string.onb_welcome_2,
                Icons.Outlined.PhoneAndroid to R.string.onb_welcome_3,
            ).forEach { (icon, text) ->
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.brand, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.size(14.dp))
                    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(stringResource(R.string.onb_start), onClick = onNext)
    }
}

@Composable
private fun RoleStep(
    selected: DeviceRole,
    onSelect: (DeviceRole) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.onb_role_title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.onb_role_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        listOf(
            DeviceRole.BOTH to (R.string.role_both to R.string.role_both_hint),
            DeviceRole.CAPTURE to (R.string.role_capture to R.string.role_capture_hint),
            DeviceRole.COCKPIT to (R.string.role_cockpit to R.string.role_cockpit_hint),
            DeviceRole.VIEWER to (R.string.role_viewer to R.string.role_viewer_hint),
        ).forEach { (role, texts) ->
            val on = selected == role
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .heightIn(min = 48.dp)
                    .background(
                        if (on) MaterialTheme.colorScheme.brand.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                        RoundedCornerShape(14.dp),
                    )
                    .border(1.dp, if (on) MaterialTheme.colorScheme.brand else MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(role) })
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (role == DeviceRole.VIEWER) Icons.Outlined.Tablet else Icons.Outlined.PhoneAndroid,
                    null, tint = if (on) MaterialTheme.colorScheme.brand else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(stringResource(texts.first), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(texts.second), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(stringResource(R.string.next), onClick = onNext)
        Spacer(Modifier.height(8.dp))
        SecondaryButton(stringResource(R.string.onb_back_welcome), onClick = onBack)
    }
}

@Composable
private fun PermissionsStep(onBack: () -> Unit, onNext: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.onb_permissions_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.onb_permissions_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        PermissionList()
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(stringResource(R.string.onb_finish), onClick = onNext)
        Spacer(Modifier.height(8.dp))
        SecondaryButton(stringResource(R.string.onb_back_role), onClick = onBack)
    }
}
