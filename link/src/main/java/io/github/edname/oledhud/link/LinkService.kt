package io.github.edname.oledhud.link

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager

/**
 * Keeps [Link] reachable while the screen is off. Newer Android versions close the network for apps in the background:
 * on a real drive the messages of the car came through for about 5 s and were then lost for 20-50 s. A visible
 * foreground service is the allowed way to stay connected; its notification has a Stop button.
 */
class LinkService : Service() {
    companion object {
        private const val STOP = "stop"
        private const val CHANNEL = "link"
        @Volatile var running = false
            private set

        private fun prefs(c: Context) = c.getSharedPreferences("link", Context.MODE_PRIVATE)
        fun wanted(c: Context) = prefs(c).getBoolean("on", true)

        fun start(c: Context) {
            prefs(c).edit().putBoolean("on", true).apply()
            // Android can refuse when the app is not visible; opening the app starts it.
            try { c.startForegroundService(Intent(c, LinkService::class.java)) } catch (_: IllegalStateException) {}
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) {
            prefs(this).edit().putBoolean("on", false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (_: IllegalStateException) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        // Held for a few seconds after each message of the car only, see Link.relay.
        Link.awake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "oledhud:link").apply { setReferenceCounted(false) }
        Link.start()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        Link.awake?.let { if (it.isHeld) it.release() }
        Link.awake = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.service), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, LinkService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_hud)
            .setContentTitle(getString(R.string.service))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build())
            .build()
    }
}

/** After a restart of the phone or an update of the app, unless the user pressed Stop. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (LinkService.wanted(c)) LinkService.start(c)
    }
}
