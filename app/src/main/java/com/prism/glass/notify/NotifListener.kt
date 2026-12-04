package com.prism.glass.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.prism.glass.PrismApp

class NotifListener : NotificationListenerService() {
    private val recent = HashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val eng = PrismApp.engine ?: return
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        val route = AppRoutes.find(sbn.packageName)
        if (!eng.prefs.appOn(sbn.packageName)) return
        if (route == null && !eng.prefs.appOn("*other")) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val key = sbn.packageName + title + text
        val now = System.currentTimeMillis()
        if (now - (recent[key] ?: 0) < 5000) return
        recent[key] = now
        if (recent.size > 200) recent.clear()
        eng.mirrorPhone(route?.type ?: AppRoutes.OTHER, title.ifEmpty { route?.label ?: "Notification" }, text)
    }
}
