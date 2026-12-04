package com.honysepele.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/** Menjaga hony-ai tetap bekerja saat aplikasi ditutup dari layar. Hanya menampilkan satu notifikasi. */
class KerjaService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(SALURAN, "hony-ai bekerja", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val buka = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, SALURAN)
            .setSmallIcon(R.drawable.ic_send)
            .setContentTitle("hony-ai sedang bekerja")
            .setContentText("Ketuk untuk membuka percakapan")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(buka)
            .build()
        val tipe = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, 1, n, tipe)
        } catch (e: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val SALURAN = "kerja"
    }
}
