package app.taxicom.commandos.ui.permissions

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.taxicom.commandos.BuildConfig
import app.taxicom.commandos.R

/** One switch per permission. On asks Android to grant it, off opens the screen that revokes it. */
@Composable
fun PermissionList() {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh++
    }
    if (!BuildConfig.FULL_CAPTURE) {
        Text(
            stringResource(R.string.perm_lite_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    } else {
        SystemSwitch(SystemPermission.ACCESSIBILITY, R.string.perm_accessibility_title, R.string.perm_accessibility_short, refresh)
        SystemSwitch(SystemPermission.NOTIFICATIONS, R.string.perm_notifications_title, R.string.perm_notifications_short, refresh)
        SystemSwitch(SystemPermission.OVERLAY, R.string.perm_overlay_title, R.string.perm_overlay_short, refresh)
        SystemSwitch(SystemPermission.BATTERY, R.string.perm_battery_title, R.string.perm_battery_short, refresh)
    }
    val postGranted = remember(refresh) { ctx.isPostNotificationsGranted() }
    PermissionSwitch(
        title = stringResource(R.string.perm_post_notifications_title),
        hint = stringResource(R.string.perm_post_notifications_short),
        checked = postGranted,
        onCheckedChange = { want ->
            if (want) {
                if (Build.VERSION.SDK_INT >= 33) {
                    notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    refresh++
                }
            } else {
                openAppNotificationSettings(ctx)
            }
        },
    )
}

@Composable
private fun SystemSwitch(permission: SystemPermission, title: Int, hint: Int, refresh: Int) {
    val ctx = LocalContext.current
    val granted = remember(refresh, permission) { ctx.isSystemPermissionGranted(permission) }
    PermissionSwitch(
        title = stringResource(title),
        hint = stringResource(hint),
        checked = granted,
        onCheckedChange = { want -> openSystemPermission(ctx, permission, grant = want) },
    )
}

@Composable
private fun PermissionSwitch(title: String, hint: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
