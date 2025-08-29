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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class MediaPlayerService : Service() {
    private var mediaPlayer: MediaPlayer? = null
    private val binder = LocalBinder()
    private val notificationId = 1
    private val channelId = "MediaPlayerChannel"
    private var isMediaPlayerPrepared = AtomicBoolean(false)
    private val handler = Handler(Looper.getMainLooper())
    
    private var audioUrl: String? = null
    private var retryCount = 0
    private val maxRetries = 3
    private var isServiceDestroying = AtomicBoolean(false)
    
    inner class LocalBinder : Binder() {
        fun getService(): MediaPlayerService = this@MediaPlayerService
    }
    
    override fun onBind(intent: Intent): IBinder {
        return binder
    }
    
    override fun onCreate() {
        super.onCreate()
        android.util.Log.d("MediaPlayerService", "Service created")
        createNotificationChannel()
        isServiceDestroying.set(false)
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
        
        if (isServiceDestroying.get()) {
            android.util.Log.w("MediaPlayerService", "Service is being destroyed, skipping initialization")
            return
        }
        
        try {
            isMediaPlayerPrepared.set(false)
            releaseMediaPlayer()
            
            mediaPlayer = MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener {
                    // Media is ready to play
                    if (!isServiceDestroying.get()) {
                        isMediaPlayerPrepared.set(true)
                        retryCount = 0 // Reset retry count on success
                        android.util.Log.d("MediaPlayerService", "MediaPlayer prepared successfully")
                    }
                }
                setOnErrorListener { _, what, extra ->
                    // Handle error
                    isMediaPlayerPrepared.set(false)
                    android.util.Log.e("MediaPlayerService", "MediaPlayer error: what=$what, extra=$extra")
                    
                    // Attempt retry if not at max retries
                    if (retryCount < maxRetries && !isServiceDestroying.get()) {
                        retryCount++
                        android.util.Log.w("MediaPlayerService", "Retrying initialization (attempt $retryCount/$maxRetries)")
                        handler.postDelayed({
                            if (!isServiceDestroying.get()) {
                                initializeMediaPlayer()
                            }
                        }, 1000 * retryCount) // Exponential backoff
                    }
                    true // Consume the error
                }
                setOnCompletionListener {
                    android.util.Log.d("MediaPlayerService", "MediaPlayer playback completed")
                    if (!isServiceDestroying.get()) {
                        stopForeground(STOP_FOREGROUND_DETACH)
                    }
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            isMediaPlayerPrepared.set(false)
            android.util.Log.e("MediaPlayerService", "Error initializing MediaPlayer", e)
            
            // Attempt retry on exception
            if (retryCount < maxRetries && !isServiceDestroying.get()) {
                retryCount++
                android.util.Log.w("MediaPlayerService", "Retrying after exception (attempt $retryCount/$maxRetries)")
                handler.postDelayed({
                    if (!isServiceDestroying.get()) {
                        initializeMediaPlayer()
                    }
                }, 1000 * retryCount)
            }
        }
    }
    
    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        } catch (e: Exception) {
            android.util.Log.e("MediaPlayerService", "Error releasing MediaPlayer", e)
        }
        mediaPlayer = null
    }
    
    fun setAudioUrl(url: String) {
        audioUrl = url
        initializeMediaPlayer()
    }
    
    fun startPlayback() {
        if (isServiceDestroying.get()) {
            android.util.Log.w("MediaPlayerService", "Service is being destroyed, cannot start playback")
            return
        }
        
        mediaPlayer?.let { player ->
            try {
                if (!isMediaPlayerPrepared.get()) {
                    android.util.Log.w("MediaPlayerService", "MediaPlayer not prepared yet, waiting...")
                    // Wait a bit and try again, with a limit
                    if (retryCount < maxRetries) {
                        handler.postDelayed({
                            if (!isServiceDestroying.get()) {
                                startPlayback()
                            }
                        }, 500)
                    } else {
                        android.util.Log.e("MediaPlayerService", "MediaPlayer preparation timeout, reinitializing")
                        retryCount = 0
                        initializeMediaPlayer()
                    }
                    return
                }
                
                if (!player.isPlaying) {
                    android.util.Log.d("MediaPlayerService", "Starting playback")
                    player.start()
                    if (!isServiceDestroying.get()) {
                        startForeground(notificationId, createNotification("Playing"))
                    }
                    android.util.Log.d("MediaPlayerService", "Playback started successfully")
                } else {
                    android.util.Log.d("MediaPlayerService", "Already playing")
                }
            } catch (e: Exception) {
                android.util.Log.e("MediaPlayerService", "Error starting playback", e)
                // Try to reinitialize if there's an error
                if (!isServiceDestroying.get()) {
                    initializeMediaPlayer()
                }
            }
        } ?: run {
            android.util.Log.e("MediaPlayerService", "MediaPlayer is null")
            if (!isServiceDestroying.get()) {
                initializeMediaPlayer()
            }
        }
    }
    
    fun stopPlayback() {
        android.util.Log.d("MediaPlayerService", "Stopping playback")
        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                    android.util.Log.d("MediaPlayerService", "MediaPlayer stopped")
                } else {
                    android.util.Log.d("MediaPlayerService", "MediaPlayer already stopped")
                }
            } catch (e: Exception) {
                android.util.Log.e("MediaPlayerService", "Error stopping playback", e)
            }
        }
        stopForeground(STOP_FOREGROUND_DETACH)
        // Note: Service will be stopped only when all clients unbind
        // This allows for better lifecycle management
        android.util.Log.d("MediaPlayerService", "Foreground stopped, service still available for binding")
    }
    
    fun isPlaying(): Boolean {
        return try {
            if (isServiceDestroying.get()) {
                false
            } else {
                mediaPlayer?.isPlaying ?: false
            }
        } catch (e: Exception) {
            android.util.Log.e("MediaPlayerService", "Error checking playing state", e)
            false
        }
    }

    fun insertMediaProgress(progress: Int) {
        mediaPlayer?.let { player ->
            player.seekTo(progress)
        }
    }

    fun retrieveMediaProgress(): Int {
        mediaPlayer?.let { player ->
            val progress = player.currentPosition
            return progress
        }
        return 1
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
        
        // Mark service as destroying to prevent new operations
        isServiceDestroying.set(true)
        
        // Clear any pending handlers
        handler.removeCallbacksAndMessages(null)
        
        // Clean up media player
        releaseMediaPlayer()
        
        // Stop foreground service
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            android.util.Log.e("MediaPlayerService", "Error stopping foreground", e)
        }
    }
}
