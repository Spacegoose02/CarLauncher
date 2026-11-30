package com.spacegoose.carlauncher.media

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.spacegoose.carlauncher.notifications.NavInstruction
import com.spacegoose.carlauncher.notifications.Navigation
import com.spacegoose.carlauncher.notifications.NotificationHub

/**
 * With notification access granted:
 * - MediaSessionManager lists every app's media session (Spotify, YouTube Music, podcasts, ...).
 * - Turn-by-turn instructions from Google Maps, Waze and other navigation apps reach the dashboard.
 */
class MediaNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        val active = try { activeNotifications } catch (e: Exception) { null } ?: return
        active.filter { isNav(it) }.maxByOrNull { it.postTime }?.let { handleNav(it) }
    }

    override fun onListenerDisconnected() {
        NotificationHub.clearNavigation(null)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (isNav(sbn)) handleNav(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        NotificationHub.clearNavigation(sbn.key)
    }

    private fun isNav(sbn: StatusBarNotification) =
        Navigation.isNavigation(sbn.packageName, sbn.notification.category, sbn.isOngoing)

    private fun handleNav(sbn: StatusBarNotification) {
        val n = sbn.notification
        val extras = n.extras
        val parsed = Navigation.parse(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        ) ?: return
        val arrow = try {
            // Google Maps and others send the turn arrow as the large icon; the small icon is only the app's logo.
            n.getLargeIcon()?.loadDrawable(this)?.toBitmap(ArrowPx)
        } catch (e: Exception) {
            null
        }
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) {
            sbn.packageName
        }
        NotificationHub.setNavigation(
            sbn.key,
            NavInstruction(sbn.packageName, label, parsed.distance, parsed.instruction, parsed.eta, arrow),
        )
    }

    private fun Drawable.toBitmap(size: Int): Bitmap {
        if (this is BitmapDrawable && bitmap != null) return bitmap
        val w = intrinsicWidth.takeIf { it > 0 } ?: size
        val h = intrinsicHeight.takeIf { it > 0 } ?: size
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        setBounds(0, 0, w, h)
        draw(canvas)
        return bmp
    }

    private companion object {
        const val ArrowPx = 192
    }
}
