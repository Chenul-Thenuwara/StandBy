package app.nightstand.core

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.nightstand.R
import app.nightstand.service.MediaListenerService

/** Starts a settings screen; returns false if this phone doesn't have it. */
fun Context.tryStart(intent: Intent): Boolean = try {
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

object Perms {
    private fun granted(c: Context, permission: String) =
        ContextCompat.checkSelfPermission(c, permission) == PackageManager.PERMISSION_GRANTED

    // --- Notification access: needed to read Apple Music's "now playing" and show notifications.
    fun notificationAccess(c: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)

    fun openNotificationAccess(c: Context) {
        val component = ComponentName(c, MediaListenerService::class.java).flattenToString()
        val detail = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
        } else null
        if (detail == null || !c.tryStart(detail)) c.tryStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    // --- Draw over other apps: lets the background service open the clock by itself.
    fun overlay(c: Context): Boolean = Settings.canDrawOverlays(c)

    fun openOverlay(c: Context) {
        if (!c.tryStart(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))) {
            c.tryStart(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    // --- Battery: keep the watcher alive.
    fun batteryUnrestricted(c: Context): Boolean =
        c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) == true

    @SuppressLint("BatteryLife")
    fun openBattery(c: Context) {
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))
        if (!c.tryStart(request)) c.tryStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    // --- Notifications (Android 13+).
    fun postNotifications(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || granted(c, Manifest.permission.POST_NOTIFICATIONS)

    // --- Full-screen launches over the lock screen (Android 14+).
    fun fullScreenIntent(c: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 34) {
            c.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true
        } else true

    fun openFullScreenIntent(c: Context) {
        if (Build.VERSION.SDK_INT >= 34) {
            val i = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${c.packageName}"))
            if (!c.tryStart(i)) openAppDetails(c)
        }
    }

    // --- Optional data for widgets.
    val photoPermissions: Array<String>
        get() = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun photos(c: Context): Boolean = when {
        Build.VERSION.SDK_INT >= 34 -> granted(c, Manifest.permission.READ_MEDIA_IMAGES) ||
            granted(c, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> granted(c, Manifest.permission.READ_MEDIA_IMAGES)
        else -> granted(c, Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun calendar(c: Context): Boolean = granted(c, Manifest.permission.READ_CALENDAR)

    fun location(c: Context): Boolean = granted(c, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun openAppDetails(c: Context) {
        c.tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))
    }
}

/** Xiaomi / Redmi / POCO (MIUI & HyperOS) need a few extra switches that stock Android doesn't have. */
object Xiaomi {
    const val OP_SHOW_WHEN_LOCKED = 10020
    const val OP_BACKGROUND_START_ACTIVITY = 10021

    val isXiaomi: Boolean by lazy {
        val m = Build.MANUFACTURER.lowercase()
        val b = Build.BRAND.lowercase()
        m.contains("xiaomi") || b.contains("xiaomi") || b.contains("redmi") || b.contains("poco")
    }

    /** "Other permissions" page: Show on lock screen + Open new windows while running in the background. */
    fun openOtherPermissions(c: Context) {
        val pkg = c.packageName
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", pkg),
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
                .putExtra("extra_pkgname", pkg),
            Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", pkg),
        )
        if (candidates.none { c.tryStart(it) }) Perms.openAppDetails(c)
    }

    fun openAutostart(c: Context) {
        val candidates = listOf(
            Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
        )
        if (candidates.none { c.tryStart(it) }) Perms.openAppDetails(c)
    }

    fun openBatterySaver(c: Context) {
        val i = Intent("miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY")
            .putExtra("package_name", c.packageName)
            .putExtra("package_label", c.getString(R.string.app_name))
        if (!c.tryStart(i)) Perms.openBattery(c)
    }

    /** Reads a MIUI-only permission. Returns null when the phone won't tell us. */
    fun miuiOp(c: Context, op: Int): Boolean? = try {
        val ops = c.getSystemService(AppOpsManager::class.java)
        val method = AppOpsManager::class.java.getMethod(
            "checkOpNoThrow",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
        )
        (method.invoke(ops, op, Process.myUid(), c.packageName) as Int) == AppOpsManager.MODE_ALLOWED
    } catch (_: Throwable) {
        null
    }
}
