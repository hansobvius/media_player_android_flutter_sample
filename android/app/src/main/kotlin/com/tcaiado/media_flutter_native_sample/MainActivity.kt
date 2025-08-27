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
                INIT_AUDIO -> {
                    val url = call.argument<String>("url")
                    if (url != null) {
                        try {
                            // Just initialize the service without starting playback
                            val serviceIntent = Intent(this, MediaPlayerService::class.java)
                            bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE)
                            result.success(true)
                        } catch (e: Exception) {
                            result.error("INIT_ERROR", "Failed to initialize media player: ${e.message}", null)
                        }
                    } else {
                        result.error("URL_ERROR", "URL is null", null)
                    }
                }
                PLAY_AUDIO -> {
                    val url = call.argument<String>("url")
                    if (url != null) {
                        try {
                            // Start the service first
                            val serviceIntent = Intent(this, MediaPlayerService::class.java)
                            startService(serviceIntent)
                            
                            // Bind to service first if not already bound
                            if (!serviceBound) {
                                val bindIntent = Intent(this, MediaPlayerService::class.java)
                                bindService(bindIntent, serviceConnection, Context.BIND_AUTO_CREATE)
                                // Store for when service connects
                                pendingUrl = url
                                pendingPlay = true
                            } else {
                                // Already bound, start playback immediately
                                mediaPlayerService?.setAudioUrl(url)
                                mediaPlayerService?.startPlayback()
                            }
                            Log.d("PLAY_AUDIO", url)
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
            mediaPlayerService?.stopPlayback()
        }
    }

    companion object {
        private const val INIT_AUDIO  : String = "initAudio"
        private const val PLAY_AUDIO  : String = "playAudio"
        private const val PAUSE_AUDIO : String = "pauseAudio"
        private const val IS_PLAYING  : String = "isPlaying"
    }
}
