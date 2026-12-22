package io.github.edname.oledhud

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.util.Log

/** Waits for power (ignition) and opens the HUD. Uses neither GPS nor the screen itself. */
class PowerService : Service() {
    companion object {
        const val TAG = "OledHud"
        private const val CHANNEL = "power"

        fun start(c: Context) = c.startForegroundService(Intent(c, PowerService::class.java))

        fun charging(c: Context): Boolean {
            val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
            return i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        }

        /** Turns the screen on and opens the HUD. */
        @SuppressLint("WakelockTimeout")
        @Suppress("DEPRECATION")
        fun showHud(c: Context, why: String) {
            Log.i(TAG, "opening HUD: $why")
            c.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "oledhud:wake")
                .acquire(5_000L)
            c.startActivity(Intent(c, HudActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = showHud(c, "power connected")
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.waiting_channel), NotificationManager.IMPORTANCE_MIN),
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, HudActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_hud)
            .setContentTitle(getString(R.string.waiting))
            .setContentIntent(open)
            .build())
        registerReceiver(receiver, IntentFilter(Intent.ACTION_POWER_CONNECTED))
        Log.i(TAG, "service started")
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int) = START_STICKY

    override fun onDestroy() {
        unregisterReceiver(receiver)
        super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null
}

/** After a reboot or an app update waits for power again; if it is already there, shows the HUD at once. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        PowerService.start(c)
        // Android closes the app when it is updated, so the HUD is brought back then too.
        if (PowerService.charging(c.applicationContext)) {
            PowerService.showHud(c, "${i.action?.substringAfterLast('.')}, on power")
        }
    }
}
