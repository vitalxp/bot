package app.taxicom.commandos.ui.devices

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Tablet
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.taxicom.commandos.R
import app.taxicom.commandos.data.AccountDeviceDto
import app.taxicom.commandos.data.Session
import app.taxicom.commandos.ui.components.AmbientBackground
import app.taxicom.commandos.ui.components.BrandMark
import app.taxicom.commandos.ui.components.IconBadge
import app.taxicom.commandos.ui.components.MenuRow
import app.taxicom.commandos.ui.components.PrimaryButton
import app.taxicom.commandos.ui.components.SectionCard
import app.taxicom.commandos.ui.theme.money
import app.taxicom.core.model.DeviceRole

@Composable
fun DevicesScreen(
    session: Session?,
    thisRole: DeviceRole,
    devices: List<AccountDeviceDto>,
    onSignIn: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AmbientBackground(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            BrandMark()
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.devices_title), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.devices_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            if (session == null) {
                Text(stringResource(R.string.devices_need_account), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                PrimaryButton(stringResource(R.string.set_sign_in), onClick = onSignIn)
            } else {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconBadge(Modifier.size(72.dp)) {
                        Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(session.email, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(roleLabel(thisRole), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.money)
                }
                Spacer(Modifier.height(12.dp))
                if (devices.isNotEmpty()) {
                    SectionCard {
                        devices.forEach { d ->
                            val online = if (d.online) stringResource(R.string.online) else stringResource(R.string.offline)
                            MenuRow(
                                title = d.name,
                                subtitle = "${deviceRoleLabel(d.role)} · ${d.platforms.joinToString().ifEmpty { "—" }} · $online",
                                icon = {
                                    Icon(
                                        if (d.role.equals("VIEWER", true)) Icons.Outlined.Tablet else Icons.Outlined.PhoneAndroid,
                                        contentDescription = null,
                                    )
                                },
                                trailing = if (d.id == session.deviceId) {
                                    {
                                        Text(
                                            stringResource(R.string.this_device),
                                            color = MaterialTheme.colorScheme.money,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun deviceRoleLabel(role: String): String {
    val id = when (role.uppercase()) {
        "BOTH" -> R.string.role_both
        "CAPTURE", "READER" -> R.string.role_capture
        "COCKPIT" -> R.string.role_cockpit
        "VIEWER" -> R.string.role_viewer
        else -> null
    }
    return id?.let { stringResource(it) } ?: role
}

@Composable
private fun roleLabel(role: DeviceRole): String = stringResource(
    when (role) {
        DeviceRole.BOTH -> R.string.role_both
        DeviceRole.CAPTURE -> R.string.role_capture
        DeviceRole.COCKPIT -> R.string.role_cockpit
        DeviceRole.VIEWER -> R.string.role_viewer
    },
)
