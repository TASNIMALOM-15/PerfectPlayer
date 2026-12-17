package dev.anilbeesetti.nextplayer.core.data.repository

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.anilbeesetti.nextplayer.core.data.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Foreground service that keeps the process alive (and shows progress) while the vault moves
 * files in or out. It stops itself as soon as the repository reports no running operation.
 */
class VaultOperationService : Service(), KoinComponent {

    private val vaultRepository: VaultRepository by inject()
    private val scope = CoroutineScope(Dispatchers.Main)
    private var observeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            vaultRepository.cancelOperation()
        }
        ensureChannel()
        startForegroundCompat(buildNotification(progress = vaultRepository.progress.value))

        if (observeJob == null) {
            observeJob = scope.launch {
                vaultRepository.progress.collect { progress ->
                    if (progress == null) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, buildNotification(progress))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(progress: VaultProgress?): Notification {
        val title = getString(
            if (progress?.operation == VaultOperation.UNHIDE) {
                R.string.vault_service_unhiding
            } else {
                R.string.vault_service_hiding
            },
        )
        val cancelIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, VaultOperationService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(
                progress?.let { "${it.done}/${it.total}" + (it.currentName?.let { n -> " · $n" } ?: "") },
            )
            .setProgress(
                progress?.total ?: 0,
                progress?.done ?: 0,
                progress == null || progress.total == 0,
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.vault_service_cancel), cancelIntent)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.vault_service_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "vault_operations"
        private const val NOTIFICATION_ID = 7421
        private const val ACTION_CANCEL = "dev.anilbeesetti.nextplayer.vault.CANCEL"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, VaultOperationService::class.java),
                )
            }
        }
    }
}
