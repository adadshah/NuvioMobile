package com.nuvio.app.features.updater

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import java.io.File

/**
 * Outcome of an update install session. Android's plain installer screen only ever says "App not
 * installed"; a session says why. When Android refuses because it is busy (still compiling the
 * last install, or Play Protect's scan timed out) the same file installs fine a little later, so
 * this says so and tries again by itself, twice, before falling back to the installer screen.
 */
class UpdateInstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val attempt = intent.getIntExtra(EXTRA_ATTEMPT, 0)
        val apkFile = intent.getStringExtra(EXTRA_APK_PATH)?.let(::File)
        Log.i(TAG, "Session $sessionId status=$status attempt=$attempt message=$message")

        when (status) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                runCatching { context.startActivity(confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure {
                        runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
                        apkFile?.let { AndroidAppUpdaterPlatform.launchSystemInstaller(context, it) }
                    }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> {
                if (apkFile == null || !apkFile.exists()) return
                if (attempt < MAX_BUSY_RETRIES) {
                    Toast.makeText(
                        context,
                        "Android is busy - trying the update again in ${RETRY_DELAY_MS / 1000} seconds…" +
                            (message?.let { "\n($it)" } ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                    val appContext = context.applicationContext
                    Handler(Looper.getMainLooper()).postDelayed({
                        runCatching { AndroidAppUpdaterPlatform.installWithSession(appContext, apkFile, attempt + 1) }
                            .onFailure { AndroidAppUpdaterPlatform.launchSystemInstaller(appContext, apkFile) }
                    }, RETRY_DELAY_MS)
                } else {
                    Toast.makeText(
                        context,
                        "The update didn't install" + (message?.let { ": $it" } ?: "."),
                        Toast.LENGTH_LONG
                    ).show()
                    AndroidAppUpdaterPlatform.launchSystemInstaller(context, apkFile)
                }
            }
        }
    }

    companion object {
        private const val TAG = "UpdateInstall"
        private const val EXTRA_APK_PATH = "com.nuvio.app.updater.APK_PATH"
        private const val EXTRA_ATTEMPT = "com.nuvio.app.updater.ATTEMPT"
        private const val MAX_BUSY_RETRIES = 2
        private const val RETRY_DELAY_MS = 30_000L

        fun statusReceiver(context: Context, sessionId: Int, apkFile: File, attempt: Int): PendingIntent {
            val intent = Intent(context, UpdateInstallResultReceiver::class.java)
                .putExtra(EXTRA_APK_PATH, apkFile.absolutePath)
                .putExtra(EXTRA_ATTEMPT, attempt)
            // The installer adds the status extras, so the intent has to stay mutable.
            val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            return PendingIntent.getBroadcast(context, sessionId, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag)
        }
    }
}
