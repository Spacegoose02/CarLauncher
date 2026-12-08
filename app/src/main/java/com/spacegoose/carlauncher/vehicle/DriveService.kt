package com.spacegoose.carlauncher.vehicle

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.spacegoose.carlauncher.CarLauncherApp
import com.spacegoose.carlauncher.DashboardActivity
import com.spacegoose.carlauncher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * A quiet foreground service that lets GPS, the trip computer and the OBD-II adapter keep going while the
 * map (or any app) is full screen. It ends by itself after the car has stood still for a while with the
 * dashboard hidden, and is started again the next time the dashboard shows.
 */
class DriveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false

    private val tracker: DriveTracker get() = (application as CarLauncherApp).graph.drive

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val types = foregroundTypes(this, tracker.obdAddress)
        if (types == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), types)
        } catch (e: Exception) {
            // Not allowed right now (permission withdrawn, or started from the background): just stop.
            stopSelf()
            return START_NOT_STICKY
        }
        tracker.serviceStarted()
        if (!watching) {
            watching = true
            scope.launch {
                while (isActive) {
                    delay(CHECK_EVERY_MS)
                    if (tracker.idleLongEnough(SystemClock.elapsedRealtime())) stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        tracker.serviceStopped()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager?.getNotificationChannel(CHANNEL) == null) {
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL, "Drive tracking", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Keeps speed, the trip computer and car data going while another app is full screen."
                    setShowBadge(false)
                }
            )
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, DashboardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_drive)
            .setContentTitle("Tracking your drive")
            .setContentText("Speed, trip and car data keep running behind other apps.")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val CHANNEL = "drive"
        private const val NOTIFICATION_ID = 7
        private const val CHECK_EVERY_MS = 60_000L

        /**
         * The foreground types the service may use now, or null when it has nothing it's allowed to track
         * (Android 14+ refuses a type whose permission isn't granted).
         */
        internal fun foregroundTypes(context: Context, obdAddress: String): Int? {
            fun granted(permission: String) =
                ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
            var types = 0
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            val bluetoothOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || granted(Manifest.permission.BLUETOOTH_CONNECT)
            if (obdAddress.isNotBlank() && bluetoothOk) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            }
            return types.takeIf { it != 0 }
        }

        /** Starts the service while the dashboard is in front (Android only allows it from the foreground). */
        fun start(context: Context, tracker: DriveTracker) {
            if (foregroundTypes(context, tracker.obdAddress) == null) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, DriveService::class.java))
            } catch (e: Exception) {
                // Background start refused: the dashboard's own tracking still runs while it's on screen.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DriveService::class.java))
        }
    }
}
