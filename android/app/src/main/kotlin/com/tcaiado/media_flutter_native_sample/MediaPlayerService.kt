package com.tcaiado.media_flutter_native_sample

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class MediaPlayerService : Service() {
    private var mediaPlayer: MediaPlayer? = null
    private val binder = LocalBinder()
    private val notificationId = 1
    private val channelId = "MediaPlayerChannel"
    private var isMediaPlayerPrepared = false
    
    private var audioUrl: String? = null
    
    inner class LocalBinder : Binder() {
        fun getService(): MediaPlayerService = this@MediaPlayerService
    }
    
    override fun onBind(intent: Intent): IBinder {
        return binder
    }
    
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Media Player",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Channel for media player notifications"
            }
            
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    private fun initializeMediaPlayer() {
        val url = audioUrl
        if (url.isNullOrEmpty()) {
            android.util.Log.w("MediaPlayerService", "Cannot initialize MediaPlayer: URL is null or empty")
            return
        }
        
        try {
            isMediaPlayerPrepared = false
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener {
                    // Media is ready to play
                    isMediaPlayerPrepared = true
                    val durationMs = this.duration
                    android.util.Log.d("MediaPlayerService", "MediaPlayer prepared successfully! Duration: ${durationMs}ms (${durationMs/1000.0}s)")
                }
                setOnErrorListener { _, what, extra ->
                    // Handle error
                    isMediaPlayerPrepared = false
                    android.util.Log.e("MediaPlayerService", "MediaPlayer error: what=$what, extra=$extra")
                    false
                }
                setOnCompletionListener {
                    android.util.Log.d("MediaPlayerService", "MediaPlayer playback completed")
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            isMediaPlayerPrepared = false
            android.util.Log.e("MediaPlayerService", "Error initializing MediaPlayer", e)
            e.printStackTrace()
        }
    }
    
    fun setAudioUrl(url: String) {
        audioUrl = url
        initializeMediaPlayer()
    }
    
    fun startPlayback() {
        android.util.Log.d("MediaPlayerService", "startPlayback() called. Prepared: $isMediaPlayerPrepared")
        
        mediaPlayer?.let { player ->
            try {
                if (!isMediaPlayerPrepared) {
                    android.util.Log.w("MediaPlayerService", "MediaPlayer not prepared yet, waiting...")
                    // Wait a bit and try again
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        startPlayback()
                    }, 500)
                    return
                }
                
                if (!player.isPlaying) {
                    android.util.Log.d("MediaPlayerService", "Starting playback. Duration: ${player.duration}ms")
                    player.start()
                    startForeground(notificationId, createNotification("Playing"))
                    android.util.Log.d("MediaPlayerService", "Playback started successfully. isPlaying: ${player.isPlaying}")
                } else {
                    android.util.Log.d("MediaPlayerService", "Already playing")
                }
            } catch (e: Exception) {
                android.util.Log.e("MediaPlayerService", "Error starting playback", e)
                // Try to reinitialize if there's an error
                initializeMediaPlayer()
            }
        } ?: run {
            android.util.Log.e("MediaPlayerService", "MediaPlayer is null, reinitializing...")
            initializeMediaPlayer()
        }
    }
    
    fun stopPlayback() {
        android.util.Log.d("MediaPlayerService", "Stopping playback")
        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.pause() // Use pause instead of stop to maintain state
                    android.util.Log.d("MediaPlayerService", "MediaPlayer paused")
                } else {
                    android.util.Log.d("MediaPlayerService", "MediaPlayer already paused")
                }
            } catch (e: Exception) {
                android.util.Log.e("MediaPlayerService", "Error pausing playback", e)
            }
        }
        stopForeground(STOP_FOREGROUND_DETACH)
        // Note: Service will be stopped only when all clients unbind
        // This allows for better lifecycle management
        android.util.Log.d("MediaPlayerService", "Foreground stopped, service still available for binding")
    }
    
    fun isPlaying(): Boolean {
        return mediaPlayer?.isPlaying ?: false
    }
    
    fun getCurrentPosition(): Double {
        return try {
            if (!isMediaPlayerPrepared) {
                android.util.Log.w("MediaPlayerService", "MediaPlayer not prepared, position unavailable")
                return 0.0
            }
            val currentMs = mediaPlayer?.currentPosition ?: 0
            val positionSeconds = currentMs / 1000.0
            android.util.Log.v("MediaPlayerService", "Current position: ${positionSeconds}s")
            positionSeconds
        } catch (e: Exception) {
            android.util.Log.e("MediaPlayerService", "Error getting current position", e)
            0.0
        }
    }
    
    fun getDuration(): Double {
        return try {
            if (!isMediaPlayerPrepared) {
                android.util.Log.w("MediaPlayerService", "MediaPlayer not prepared yet, duration unavailable")
                return 0.0
            }
            
            val player = mediaPlayer
            if (player == null) {
                android.util.Log.w("MediaPlayerService", "MediaPlayer is null")
                return 0.0
            }
            
            val durationMs = player.duration
            if (durationMs <= 0) {
                android.util.Log.w("MediaPlayerService", "MediaPlayer duration is invalid: ${durationMs}ms")
                return 0.0
            }
            
            val durationSeconds = durationMs / 1000.0
            android.util.Log.d("MediaPlayerService", "Duration: ${durationSeconds}s (${durationMs}ms)")
            durationSeconds
        } catch (e: Exception) {
            android.util.Log.e("MediaPlayerService", "Error getting duration", e)
            0.0
        }
    }
    
    fun seekTo(positionSeconds: Double) {
        try {
            if (!isMediaPlayerPrepared) {
                android.util.Log.w("MediaPlayerService", "MediaPlayer not prepared, cannot seek")
                return
            }
            
            // Validate position
            val duration = getDuration()
            val clampedPosition = positionSeconds.coerceIn(0.0, duration)
            
            val positionMs = (clampedPosition * 1000).toInt() // Convert seconds to milliseconds
            mediaPlayer?.seekTo(positionMs)
            android.util.Log.d("MediaPlayerService", "Seeked to position: ${clampedPosition}s (${positionMs}ms)")
        } catch (e: Exception) {
            android.util.Log.e("MediaPlayerService", "Error seeking to position: $positionSeconds", e)
        }
    }
    
    private fun createNotification(status: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Audio Player")
            .setContentText("Big Buck Bunny - $status")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        android.util.Log.d("MediaPlayerService", "Client unbound")
        // If not playing, stop the service when client unbinds
        if (!isPlaying()) {
            android.util.Log.d("MediaPlayerService", "Not playing, stopping service")
            stopSelf()
        }
        return false // Don't allow rebinding to the same instance
    }

    override fun onDestroy() {
        super.onDestroy()
        android.util.Log.d("MediaPlayerService", "Service being destroyed")
        mediaPlayer?.let { player ->
            if (player.isPlaying) {
                player.stop()
            }
            player.release()
        }
        mediaPlayer = null
    }
}
