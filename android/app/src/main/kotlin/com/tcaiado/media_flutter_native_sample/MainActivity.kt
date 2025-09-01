package com.tcaiado.media_flutter_native_sample

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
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
            serviceBound = false
            mediaPlayerService = null
        }
    }
    
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName).setMethodCallHandler { call, result ->
            when (call.method) {
                PLAY_AUDIO -> {
                    val url = call.argument<String>("url")
                    if (url != null) {
                        try {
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
                GET_CURRENT_POSITION -> {
                    if (serviceBound) {
                        val currentPosition = mediaPlayerService?.getCurrentPosition() ?: 0.0
                        result.success(currentPosition)
                    } else {
                        result.success(0.0) // Service not bound means position is 0
                    }
                }
                GET_DURATION -> {
                    if (serviceBound) {
                        val duration = mediaPlayerService?.getDuration() ?: 0.0
                        result.success(duration)
                    } else {
                        result.success(0.0) // Service not bound means no duration
                    }
                }
                SEEK_TO -> {
                    val position = call.argument<Double>("position")
                    if (position != null && serviceBound) {
                        try {
                            mediaPlayerService?.seekTo(position)
                            result.success(true)
                        } catch (e: Exception) {
                            result.error("SEEK_ERROR", "Failed to seek to position: ${e.message}", null)
                        }
                    } else {
                        if (position == null) {
                            result.error("POSITION_ERROR", "Position parameter is null", null)
                        } else {
                            result.error("SERVICE_ERROR", "Service not bound", null)
                        }
                    }
                }
                else -> {
                    result.notImplemented()
                }
            }
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
            // Service will manage its own lifecycle based on playback state
        }
    }

    companion object {
        private const val PLAY_AUDIO  : String = "playAudio"
        private const val PAUSE_AUDIO : String = "pauseAudio"
        private const val IS_PLAYING  : String = "isPlaying"
        private const val GET_CURRENT_POSITION : String = "getCurrentPosition"
        private const val GET_DURATION : String = "getDuration"
        private const val SEEK_TO : String = "seekTo"
    }
}
