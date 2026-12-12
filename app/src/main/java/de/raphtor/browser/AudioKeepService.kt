package de.raphtor.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** Haelt die App am Leben, solange im Hintergrund Audio laeuft (Musik, Podcasts, Video-Ton). Beendet sich selbst, wenn die Wiedergabe endet. */
class AudioKeepService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var quiet = 0
    private val check = object : Runnable {
        override fun run() {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            quiet = if (am.isMusicActive) 0 else quiet + 1
            if (quiet >= 3) { stopSelf(); return }
            handler.postDelayed(this, 10000)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == "stop") {
            MainActivity.stopMedia?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("raphtor_audio", "Wiedergabe im Hintergrund", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, AudioKeepService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, "raphtor_audio")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Raphtor")
            .setContentText("Wiedergabe läuft im Hintergrund")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_media_pause), "Pause & Beenden", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(7, n)
        handler.removeCallbacks(check); quiet = 0
        handler.postDelayed(check, 10000)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(check)
        super.onDestroy()
    }
}
