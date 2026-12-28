package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

data class MediaNotificationSnapshot(
    val title: String = "NoteCraft",
    val subtitle: String = "Note Block Studio",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speedMultiplier: Float = 1f
)

/**
 * Lightweight bridge connecting NoteCraftViewModel to the foreground media service
 * so lock-screen/notification controls & hardware media buttons work seamlessly.
 */
object PlaybackServiceBridge {
    @Volatile var snapshot: MediaNotificationSnapshot = MediaNotificationSnapshot()
    @Volatile var onPlayPause: (() -> Unit)? = null
    @Volatile var onNext: (() -> Unit)? = null
    @Volatile var onPrevious: (() -> Unit)? = null
    @Volatile var onStop: (() -> Unit)? = null
    @Volatile var onSeekTo: ((Long) -> Unit)? = null

    fun syncAndShow(context: Context, newSnapshot: MediaNotificationSnapshot) {
        snapshot = newSnapshot
        val intent = Intent(context, NoteCraftPlaybackService::class.java).apply {
            action = NoteCraftPlaybackService.ACTION_UPDATE
        }
        runCatching {
            if (newSnapshot.isPlaying) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }.onFailure {
            Log.w("NoteCraftService", "Unable to update playback notification: ${it.message}")
        }
    }

    fun stopService(context: Context) {
        val intent = Intent(context, NoteCraftPlaybackService::class.java).apply {
            action = NoteCraftPlaybackService.ACTION_STOP
        }
        runCatching { context.startService(intent) }
    }
}

/**
 * Foreground mediaPlayback service holding a PARTIAL_WAKE_LOCK, MediaSession, and
 * MediaStyle notification so Android never throttles or starves background audio rendering.
 */
class NoteCraftPlaybackService : Service() {

    companion object {
        const val CHANNEL_ID = "notecraft_playback"
        const val NOTIFICATION_ID = 4401

        const val ACTION_UPDATE = "com.example.notecraft.ACTION_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.notecraft.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.notecraft.ACTION_NEXT"
        const val ACTION_PREV = "com.example.notecraft.ACTION_PREV"
        const val ACTION_STOP = "com.example.notecraft.ACTION_STOP"
    }

    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var cachedArt: Bitmap? = null
    private var isInForeground = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NoteCraft::AudioWakeLock")?.apply {
            setReferenceCounted(false)
        }

        cachedArt = runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4; inPreferredConfig = Bitmap.Config.RGB_565 }
            BitmapFactory.decodeResource(resources, R.drawable.img_album_cover, opts)
        }.getOrNull()

        mediaSession = MediaSession(this, "NoteCraftMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { PlaybackServiceBridge.onPlayPause?.invoke() }
                override fun onPause() { PlaybackServiceBridge.onPlayPause?.invoke() }
                override fun onSkipToNext() { PlaybackServiceBridge.onNext?.invoke() }
                override fun onSkipToPrevious() { PlaybackServiceBridge.onPrevious?.invoke() }
                override fun onStop() {
                    PlaybackServiceBridge.onStop?.invoke()
                    stopPlaybackAndSelf()
                }
                override fun onSeekTo(pos: Long) { PlaybackServiceBridge.onSeekTo?.invoke(pos) }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> PlaybackServiceBridge.onPlayPause?.invoke()
            ACTION_NEXT -> PlaybackServiceBridge.onNext?.invoke()
            ACTION_PREV -> PlaybackServiceBridge.onPrevious?.invoke()
            ACTION_STOP -> {
                PlaybackServiceBridge.onStop?.invoke()
                stopPlaybackAndSelf()
                return START_NOT_STICKY
            }
        }
        updateMediaStateAndNotification(PlaybackServiceBridge.snapshot)
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing if user only swiped home; only clean up when user explicitly stops from notification
        if (!PlaybackServiceBridge.snapshot.isPlaying) {
            stopPlaybackAndSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseWakeLock()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        cachedArt?.recycle()
        cachedArt = null
        super.onDestroy()
    }

    private fun updateMediaStateAndNotification(snap: MediaNotificationSnapshot) {
        if (snap.isPlaying) {
            acquireWakeLock()
        } else {
            releaseWakeLock()
        }

        val session = mediaSession
        if (session != null) {
            val actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SEEK_TO
            val stateCode = if (snap.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(
                        stateCode,
                        snap.positionMs.coerceAtLeast(0L),
                        if (snap.isPlaying) snap.speedMultiplier.coerceIn(0.25f, 3.0f) else 0f
                    )
                    .build()
            )
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, snap.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, snap.subtitle)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, snap.durationMs.coerceAtLeast(0L))
                    .apply { cachedArt?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                    .build()
            )
        }

        val notification = buildNotification(snap)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (snap.isPlaying) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                isInForeground = true
            }.onFailure {
                nm?.notify(NOTIFICATION_ID, notification)
            }
        } else {
            if (isInForeground) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(false)
                }
                isInForeground = false
            }
            nm?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(snap: MediaNotificationSnapshot): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            getString(R.string.cd_previous),
            servicePendingIntent(ACTION_PREV, 1)
        ).build()

        val playPauseAction = Notification.Action.Builder(
            if (snap.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (snap.isPlaying) getString(R.string.cd_pause) else getString(R.string.cd_play),
            servicePendingIntent(ACTION_PLAY_PAUSE, 2)
        ).build()

        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            getString(R.string.cd_next),
            servicePendingIntent(ACTION_NEXT, 3)
        ).build()

        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.cd_close),
            servicePendingIntent(ACTION_STOP, 4)
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
            .apply { mediaSession?.sessionToken?.let { setMediaSession(it) } }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(snap.title)
            .setContentText(snap.subtitle)
            .setContentIntent(contentPending)
            .setDeleteIntent(servicePendingIntent(ACTION_STOP, 5))
            .setLargeIcon(cachedArt)
            .setOnlyAlertOnce(true)
            .setOngoing(snap.isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(mediaStyle)
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, NoteCraftPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "NoteCraft Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background music playback controls for NoteCraft"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        runCatching {
            val wl = wakeLock ?: return
            if (!wl.isHeld) {
                // Safety timeout of 6 hours so wake lock can never leak indefinitely
                wl.acquire(6 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            val wl = wakeLock ?: return
            if (wl.isHeld) wl.release()
        }
    }

    private fun stopPlaybackAndSelf() {
        releaseWakeLock()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        isInForeground = false
        stopSelf()
    }
}
