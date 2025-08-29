package com.tcaiado.media_flutter_native_sample

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity: FlutterActivity() {
    private val channelName = "com.tcaiado.media_flutter_native_sample/media_player"
    private var mediaPlayerService: MediaPlayerService? = null
    private var serviceBound = false
    private var pendingUrl: String? = null
    private var pendingPlay = false
    private var methodChannel: MethodChannel? = null
    
    // Audio focus management
    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private val handler = Handler(Looper.getMainLooper())
    
    // Service validation
    private var lastServiceValidation = 0L
    private val SERVICE_VALIDATION_INTERVAL = 5000L // 5 seconds
    
    // State persistence
    private lateinit var sharedPreferences: SharedPreferences
    private val PREFS_NAME = "MediaPlayerPrefs"
    private val KEY_WAS_PLAYING = "was_playing"
    private val KEY_URL = "url"
    private val KEY_POSITION = "position"
    
    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                Log.d("AudioFocus", "Audio focus gained")
                hasAudioFocus = true
                methodChannel?.invokeMethod("onAudioFocusGained", null)
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                Log.d("AudioFocus", "Audio focus lost permanently")
                hasAudioFocus = false
                methodChannel?.invokeMethod("onAudioFocusLost", null)
                abandonAudioFocus()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                Log.d("AudioFocus", "Audio focus lost temporarily")
                hasAudioFocus = false
                methodChannel?.invokeMethod("onAudioFocusLost", null)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                Log.d("AudioFocus", "Audio focus lost temporarily, can duck")
                // Could implement ducking here
                methodChannel?.invokeMethod("onAudioFocusLost", null)
            }
        }
    }
    
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as MediaPlayerService.LocalBinder
            mediaPlayerService = binder.getService()
            serviceBound = true
            
            // Handle pending operations
            if (pendingPlay && pendingUrl != null) {
                mediaPlayerService?.setAudioUrl(pendingUrl!!)
                mediaPlayerService?.startPlayback()
                pendingPlay = false
                pendingUrl = null
            }
        }
        
        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w("ServiceConnection", "Service disconnected unexpectedly")
            serviceBound = false
            mediaPlayerService = null
            methodChannel?.invokeMethod("onServiceDisconnected", null)
        }
    }
    
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        
        // Initialize audio manager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        
        // Initialize shared preferences
        sharedPreferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        
        methodChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName)
        methodChannel?.setMethodCallHandler { call, result ->
            when (call.method) {
                PLAY_AUDIO -> {
                    val url = call.argument<String>("url")
                    if (url != null) {
                        try {
                            // Request audio focus before playing
                            if (!requestAudioFocus()) {
                                result.error("AUDIO_FOCUS_ERROR", "Could not obtain audio focus", null)
                                return@setMethodCallHandler
                            }
                            
                            // Always start service first (for background execution)
                            val serviceIntent = Intent(this, MediaPlayerService::class.java)
                            startService(serviceIntent)
                            
                            // Then bind for communication
                            if (!serviceBound) {
                                bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE)
                                // Store pending action for when service connects
                                pendingUrl = url
                                pendingPlay = true
                            } else {
                                // Service already bound, play immediately
                                mediaPlayerService?.setAudioUrl(url)
                                mediaPlayerService?.startPlayback()
                            }
                            Log.d("PLAY_AUDIO", "Playing: $url")
                            result.success(true)
                        } catch (e: Exception) {
                            result.error("SERVICE_ERROR", "Failed to start media player service: ${e.message}", null)
                        }
                    } else {
                        result.error("URL_ERROR", "URL is null", null)
                    }
                }
                PAUSE_AUDIO -> {
                    try {
                        if (serviceBound) {
                            mediaPlayerService?.stopPlayback()
                        }
                        // Release audio focus when pausing
                        abandonAudioFocus()
                        // The service will stop itself via stopSelf() in stopPlayback()
                        result.success(true)
                    } catch (e: Exception) {
                        result.error("SERVICE_ERROR", "Failed to stop media player service: ${e.message}", null)
                    }
                }
                IS_PLAYING -> {
                    if (serviceBound) {
                        val isPlaying = mediaPlayerService?.isPlaying() ?: false
                        result.success(isPlaying)
                    } else {
                        result.success(false) // Service not bound means not playing
                    }
                }
                CURRENT_PROGRESSION -> {
                    try {
                        var progression = 0
                        if (serviceBound) {
                            mediaPlayerService?.let { player ->
                                progression = player.retrieveMediaProgress()
                            }
                            result.success(progression)
                        } else {
                            result.success(progression)
                        }
                    } catch (e: Exception) {
                        Log.d("SERVICE_ERROR $CURRENT_PROGRESSION", "Failed to retrieve current media player progression: ${e.message}", null)
                    }

                }
                VALIDATE_SERVICE_STATE -> {
                    try {
                        val isValid = validateServiceState()
                        result.success(isValid)
                    } catch (e: Exception) {
                        Log.e("SERVICE_VALIDATION", "Failed to validate service state: ${e.message}")
                        result.error("VALIDATION_ERROR", "Service validation failed: ${e.message}", null)
                    }
                }
                PERSIST_STATE -> {
                    try {
                        val wasPlaying = call.argument<Boolean>("wasPlaying") ?: false
                        val url = call.argument<String>("url")
                        val position = call.argument<Int>("position") ?: 0
                        
                        persistState(wasPlaying, url, position)
                        result.success(true)
                    } catch (e: Exception) {
                        Log.e("STATE_PERSISTENCE", "Failed to persist state: ${e.message}")
                        result.error("PERSISTENCE_ERROR", "Failed to persist state: ${e.message}", null)
                    }
                }
                GET_PERSISTED_STATE -> {
                    try {
                        val state = getPersistedState()
                        result.success(state)
                    } catch (e: Exception) {
                        Log.e("STATE_PERSISTENCE", "Failed to get persisted state: ${e.message}")
                        result.error("PERSISTENCE_ERROR", "Failed to get persisted state: ${e.message}", null)
                    }
                }
                SEEK_TO -> {
                    try {
                        val position = call.argument<Int>("position") ?: 0
                        if (serviceBound) {
                            mediaPlayerService?.insertMediaProgress(position)
                        }
                        result.success(true)
                    } catch (e: Exception) {
                        result.error("SEEK_ERROR", "Failed to seek: ${e.message}", null)
                    }
                }
                else -> {
                    result.notImplemented()
                }
            }
        }
    }
    
    private fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            
            audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttributes)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusChangeListener, handler)
                .build()
            
            val result = audioManager.requestAudioFocus(audioFocusRequest!!)
            hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            Log.d("AudioFocus", "Audio focus request result: $result")
            hasAudioFocus
        } else {
            @Suppress("DEPRECATION")
            val result = audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
            hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            Log.d("AudioFocus", "Audio focus request result (legacy): $result")
            hasAudioFocus
        }
    }
    
    private fun abandonAudioFocus() {
        if (hasAudioFocus) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { request ->
                    audioManager.abandonAudioFocusRequest(request)
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(audioFocusChangeListener)
            }
            hasAudioFocus = false
            Log.d("AudioFocus", "Audio focus abandoned")
        }
    }
    
    private fun validateServiceState(): Boolean {
        val currentTime = System.currentTimeMillis()
        
        // Rate limit validation requests
        if (currentTime - lastServiceValidation < SERVICE_VALIDATION_INTERVAL) {
            Log.d("ServiceValidation", "Validation rate limited, returning last known state")
            return serviceBound && mediaPlayerService != null
        }
        
        lastServiceValidation = currentTime
        
        return try {
            if (!serviceBound || mediaPlayerService == null) {
                Log.w("ServiceValidation", "Service not bound or null")
                false
            } else {
                // Try to call a method on the service to ensure it's responsive
                mediaPlayerService?.isPlaying() // This will throw if service is dead
                Log.d("ServiceValidation", "Service validation successful")
                true
            }
        } catch (e: Exception) {
            Log.e("ServiceValidation", "Service validation failed: ${e.message}")
            // Service is not responsive, try to reconnect
            serviceBound = false
            mediaPlayerService = null
            false
        }
    }
    
    private fun persistState(wasPlaying: Boolean, url: String?, position: Int) {
        try {
            with(sharedPreferences.edit()) {
                putBoolean(KEY_WAS_PLAYING, wasPlaying)
                putString(KEY_URL, url)
                putInt(KEY_POSITION, position)
                apply()
            }
            Log.d("StatePersistence", "State persisted: playing=$wasPlaying, url=$url, position=$position")
        } catch (e: Exception) {
            Log.e("StatePersistence", "Failed to persist state", e)
        }
    }
    
    private fun getPersistedState(): Map<String, Any?> {
        return try {
            val wasPlaying = sharedPreferences.getBoolean(KEY_WAS_PLAYING, false)
            val url = sharedPreferences.getString(KEY_URL, null)
            val position = sharedPreferences.getInt(KEY_POSITION, 0)
            
            Log.d("StatePersistence", "Retrieved persisted state: playing=$wasPlaying, url=$url, position=$position")
            
            mapOf(
                "wasPlaying" to wasPlaying,
                "url" to url,
                "position" to position
            )
        } catch (e: Exception) {
            Log.e("StatePersistence", "Failed to get persisted state", e)
            emptyMap()
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        
        // Clean up audio focus
        abandonAudioFocus()
        
        // Clean up service connection
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
            // Service will manage its own lifecycle based on playback state
        }
        
        // Clear method channel
        methodChannel = null
    }

    companion object {
        private const val PLAY_AUDIO          : String = "playAudio"
        private const val PAUSE_AUDIO         : String = "pauseAudio"
        private const val IS_PLAYING          : String = "isPlaying"
        private const val CURRENT_PROGRESSION : String = "currentProgression"
        private const val VALIDATE_SERVICE_STATE : String = "validateServiceState"
        private const val PERSIST_STATE       : String = "persistState"
        private const val GET_PERSISTED_STATE : String = "getPersistedState"
        private const val SEEK_TO             : String = "seekTo"
    }
}
