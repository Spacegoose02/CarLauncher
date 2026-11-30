package com.spacegoose.carlauncher.media

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.spacegoose.carlauncher.notifications.CallRole
import com.spacegoose.carlauncher.notifications.IncomingCall
import com.spacegoose.carlauncher.notifications.IncomingMessage
import com.spacegoose.carlauncher.notifications.Messages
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
        active.forEach { if (!isNav(it)) onNotificationPosted(it) }
    }

    override fun onListenerDisconnected() {
        NotificationHub.clearNavigation(null)
        NotificationHub.clearCall(null)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val category = sbn.notification.category
        when {
            isNav(sbn) -> handleNav(sbn)
            Messages.isCall(category) -> handleCall(sbn)
            Messages.isMessage(sbn.packageName, category) -> handleMessage(sbn)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        NotificationHub.clearNavigation(sbn.key)
        NotificationHub.removeMessage(sbn.key)
        NotificationHub.clearCall(sbn.key)
    }

    private fun handleMessage(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val last = style?.messages?.lastOrNull()
        val extras = n.extras
        val sender = last?.person?.name?.toString()
            ?: style?.conversationTitle?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: return
        val text = (last?.text ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim()
        if (text.isNullOrEmpty() || Messages.isSummaryText(text)) return
        val reply = n.actions?.firstNotNullOfOrNull { action ->
            val input = action.remoteInputs?.firstOrNull { it.allowFreeFormInput } ?: return@firstNotNullOfOrNull null
            action.actionIntent?.let { it to input }
        }
        NotificationHub.putMessage(
            IncomingMessage(sbn.key, sbn.packageName, labelOf(sbn.packageName), sender, text, sbn.postTime, reply != null),
            reply,
        )
    }

    private fun handleCall(sbn: StatusBarNotification) {
        val n = sbn.notification
        val actions = n.actions.orEmpty()
        val answer = actions.firstOrNull { Messages.callActionRole(it.title?.toString().orEmpty()) == CallRole.ANSWER }
        val decline = actions.firstOrNull { Messages.callActionRole(it.title?.toString().orEmpty()) == CallRole.DECLINE }
        // Only a ringing call has an answer button; an ongoing call's notification just has hang up.
        if (answer == null) {
            NotificationHub.clearCall(sbn.key)
            return
        }
        val caller = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.ifBlank { null } ?: "Incoming call"
        NotificationHub.setCall(
            IncomingCall(sbn.key, caller, labelOf(sbn.packageName), canAnswer = true),
            answer.actionIntent,
            decline?.actionIntent,
        )
    }

    private fun labelOf(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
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
        val label = labelOf(sbn.packageName)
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
