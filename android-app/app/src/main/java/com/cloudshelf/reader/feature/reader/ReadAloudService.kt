package com.cloudshelf.reader.feature.reader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import com.cloudshelf.reader.MainActivity
import com.cloudshelf.reader.R

/**
 * Foreground MediaPlayback service keeping Read Aloud active while the user navigates or locks
 * the screen, exposing transport controls via notification & MediaSession.
 */
class ReadAloudService : Service() {

    interface Controls {
        fun play()
        fun pause()
        fun skip(forward: Boolean)
        fun stop()
    }

    private var mediaSession: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Read Aloud", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
        mediaSession = MediaSession(this, "CloudShelf Read Aloud").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { controls?.play() }
                override fun onPause() { controls?.pause() }
                override fun onSkipToNext() { controls?.skip(true) }
                override fun onSkipToPrevious() { controls?.skip(false) }
                override fun onFastForward() { controls?.skip(true) }
                override fun onRewind() { controls?.skip(false) }
                override fun onStop() { controls?.stop() }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> controls?.play()
            ACTION_PAUSE -> controls?.pause()
            ACTION_BACK -> controls?.skip(false)
            ACTION_FORWARD -> controls?.skip(true)
            ACTION_STOP -> {
                controls?.stop()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val title = (intent?.getStringExtra(EXTRA_TITLE) ?: lastTitle).ifBlank { getString(R.string.app_name) }
        val playing = intent?.getBooleanExtra(EXTRA_PLAYING, lastPlaying) ?: lastPlaying
        lastTitle = title
        lastPlaying = playing

        mediaSession?.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "CloudShelf Read Aloud")
                .build()
        )
        mediaSession?.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_REWIND or
                        PlaybackState.ACTION_FAST_FORWARD or
                        PlaybackState.ACTION_STOP
                )
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    1f
                )
                .build()
        )

        val notification = buildNotification(title, playing)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(title: String, playing: Boolean): Notification {
        fun action(iconRes: Int, label: String, actionName: String) = Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            label,
            PendingIntent.getService(
                this,
                actionName.hashCode(),
                Intent(this, ReadAloudService::class.java).setAction(actionName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ).build()

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(if (playing) "Reading aloud..." else "Paused")
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setColor(0xFF1B6EF3.toInt())
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openIntent)
            .setOngoing(playing)
            .setDeleteIntent(
                PendingIntent.getService(
                    this,
                    1,
                    Intent(this, ReadAloudService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .addAction(action(android.R.drawable.ic_media_rew, "Back", ACTION_BACK))
            .addAction(
                if (playing) action(android.R.drawable.ic_media_pause, "Pause", ACTION_PAUSE)
                else action(android.R.drawable.ic_media_play, "Play", ACTION_PLAY)
            )
            .addAction(action(android.R.drawable.ic_media_ff, "Forward", ACTION_FORWARD))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Stop", ACTION_STOP))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        controls?.stop()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "cloudshelf_read_aloud"
        private const val NOTIFICATION_ID = 107
        private const val ACTION_PLAY = "com.cloudshelf.reader.readaloud.PLAY"
        private const val ACTION_PAUSE = "com.cloudshelf.reader.readaloud.PAUSE"
        private const val ACTION_BACK = "com.cloudshelf.reader.readaloud.BACK"
        private const val ACTION_FORWARD = "com.cloudshelf.reader.readaloud.FORWARD"
        private const val ACTION_STOP = "com.cloudshelf.reader.readaloud.STOP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PLAYING = "playing"

        private var lastTitle = ""
        private var lastPlaying = false

        @Volatile
        var controls: Controls? = null

        fun show(context: Context, title: String, playing: Boolean) {
            val intent = Intent(context, ReadAloudService::class.java)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_PLAYING, playing)
            runCatching { context.startForegroundService(intent) }
        }

        fun hide(context: Context) {
            runCatching { context.stopService(Intent(context, ReadAloudService::class.java)) }
        }
    }
}
