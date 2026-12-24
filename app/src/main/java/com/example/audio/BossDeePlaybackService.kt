package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class BossDeePlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                onStopCallback?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> onToggleCallback?.invoke()
            ACTION_PREV -> onPrevCallback?.invoke()
            ACTION_NEXT -> onNextCallback?.invoke()
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "BossDee Music"
                val artist = intent.getStringExtra(EXTRA_ARTIST) ?: "DJ Boss Dee"
                val playing = intent.getBooleanExtra(EXTRA_PLAYING, false)
                val notification = buildNotification(title, artist, playing)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (_: Exception) {
                    // Gracefully ignore if platform restricts foreground start while backgrounded
                }
            }
        }
        return START_STICKY
    }

    private fun buildNotification(title: String, artist: String, playing: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val prevIntent = serviceActionIntent(requestCode = 10, action = ACTION_PREV)
        val toggleIntent = serviceActionIntent(requestCode = 11, action = ACTION_TOGGLE)
        val nextIntent = serviceActionIntent(requestCode = 12, action = ACTION_NEXT)
        val stopIntent = serviceActionIntent(requestCode = 13, action = ACTION_STOP)
        val largeIcon = try {
            BitmapFactory.decodeResource(resources, R.drawable.img_boss_dee_icon)
        } catch (_: Exception) {
            null
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.img_boss_dee_icon)
            .setLargeIcon(largeIcon)
            .setContentTitle(title)
            .setContentText(artist)
            .setSubText("BossDee Music")
            .setContentIntent(openIntent)
            .setDeleteIntent(stopIntent)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevIntent)
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                toggleIntent
            )
            .addAction(android.R.drawable.ic_media_next, "Next", nextIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    private fun serviceActionIntent(requestCode: Int, action: String): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, BossDeePlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "BossDee Music Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background audio playback controls for BossDee Music"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "boss_dee_media_channel"
        private const val NOTIFICATION_ID = 7001
        private const val ACTION_UPDATE = "com.example.audio.UPDATE"
        private const val ACTION_TOGGLE = "com.example.audio.TOGGLE"
        private const val ACTION_PREV = "com.example.audio.PREV"
        private const val ACTION_NEXT = "com.example.audio.NEXT"
        private const val ACTION_STOP = "com.example.audio.STOP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_PLAYING = "playing"

        @Volatile
        var onToggleCallback: (() -> Unit)? = null

        @Volatile
        var onPrevCallback: (() -> Unit)? = null

        @Volatile
        var onNextCallback: (() -> Unit)? = null

        @Volatile
        var onStopCallback: (() -> Unit)? = null

        fun updateNotification(context: Context, title: String, artist: String, playing: Boolean) {
            try {
                val intent = Intent(context, BossDeePlaybackService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_ARTIST, artist)
                    putExtra(EXTRA_PLAYING, playing)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
            }
        }

        fun stopService(context: Context) {
            try {
                context.stopService(Intent(context, BossDeePlaybackService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
