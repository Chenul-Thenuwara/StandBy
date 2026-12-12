package app.nightstand.update

import app.nightstand.i18n.T

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * Hears back from Android's installer about an update (not exported: only the installer, through
 * the PendingIntent AppUpdates gives it, can reach this).
 */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android's "Update this app?" screen.
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm == null) {
                    AppUpdates.onInstallFinished(false, null)
                    return
                }
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { AppUpdates.onInstallFinished(false, T("Android didn't show the install screen. Try again.")) }
            }
            PackageInstaller.STATUS_SUCCESS -> AppUpdates.onInstallFinished(true, null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> AppUpdates.onInstallFinished(false, T("The update was cancelled."))
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            -> AppUpdates.onInstallFinished(
                false,
                T("Android couldn't install this update over your copy. If you built Nightstand yourself, uninstall it first, then install the version from GitHub."),
            )
            PackageInstaller.STATUS_FAILURE_STORAGE -> AppUpdates.onInstallFinished(false, T("There isn't enough free space for the update."))
            else -> AppUpdates.onInstallFinished(false, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }
}
