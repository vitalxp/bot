package app.taxicom.commandos.ui.permissions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import app.taxicom.commandos.capture.OrderNotificationListener

enum class SystemPermission {
    NOTIFICATIONS,
    ACCESSIBILITY,
    OVERLAY,
    BATTERY,
}

fun Context.isSystemPermissionGranted(permission: SystemPermission): Boolean = when (permission) {
    SystemPermission.NOTIFICATIONS -> secureEnabled(
        "enabled_notification_listeners",
        ComponentName(this, OrderNotificationListener::class.java),
    )
    SystemPermission.ACCESSIBILITY -> secureEnabled(
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ComponentName(packageName, "app.taxicom.commandos.capture.OfferAccessibilityService"),
    )
    SystemPermission.OVERLAY -> Settings.canDrawOverlays(this)
    SystemPermission.BATTERY -> {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(packageName)
    }
}

fun Context.isPostNotificationsGranted(): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

private fun Context.secureEnabled(setting: String, component: ComponentName): Boolean {
    val raw = Settings.Secure.getString(contentResolver, setting) ?: return false
    val full = component.flattenToString()
    val short = component.flattenToShortString()
    return raw.split(':').any { it.equals(full, ignoreCase = true) || it.equals(short, ignoreCase = true) }
}

fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

/** Opens the narrowest system screen we can, so the user is not dropped into a full app list. */
fun openSystemPermission(context: Context, permission: SystemPermission, grant: Boolean = true): Boolean {
    if (!grant && permission == SystemPermission.BATTERY) {
        return startPermissionIntent(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
    val pkg = context.packageName
    val intents = when (permission) {
        SystemPermission.NOTIFICATIONS -> buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(context, OrderNotificationListener::class.java).flattenToString(),
                    ),
                )
            }
            add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        SystemPermission.ACCESSIBILITY -> {
            // DETAILS_SETTINGS needs a privileged permission, so the system shows the full
            // Accessibility list. The in-app guide names the TaxiCom row and the back arrow.
            val component = ComponentName(pkg, "app.taxicom.commandos.capture.OfferAccessibilityService").flattenToString()
            val args = Bundle().apply { putString(":settings:fragment_args_key", component) }
            listOf(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    putExtra(":settings:fragment_args_key", component)
                    putExtra(":settings:show_fragment_args", args)
                },
            )
        }
        SystemPermission.OVERLAY -> listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg")),
        )
        SystemPermission.BATTERY -> listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
    }
    for (intent in intents) {
        if (startPermissionIntent(context, intent)) return true
    }
    return false
}

private fun startPermissionIntent(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: Exception) {
    false
}
