# Android Layer - Media Player Service Architecture

This document explains the Android-specific implementation of the media player service architecture, focusing on the ServiceConnection pattern and native Android components.

## 🏗️ Architecture Overview

```
┌─────────────────┐    Method Channel    ┌──────────────────┐
│   Flutter UI    │ ←─────────────────→ │   MainActivity   │
│   (Dart)        │                     │   (Kotlin)       │
└─────────────────┘                     └──────────────────┘
                                                    │
                                            Service Binding
                                                    │
                                                    ▼
                                        ┌──────────────────┐
                                        │ MediaPlayerService│
                                        │   (Foreground)   │
                                        └──────────────────┘
```

## 📁 File Structure

```
android/
├── app/src/main/kotlin/com/tcaiado/media_flutter_native_sample/
│   ├── MainActivity.kt           # Flutter Activity + Service Binding
│   └── MediaPlayerService.kt     # Background Media Service
├── app/src/main/AndroidManifest.xml  # Service Declaration + Permissions
└── README.md                     # This documentation
```

## 🔗 ServiceConnection Deep Dive

### What is ServiceConnection?

`ServiceConnection` is Android's mechanism for establishing **bidirectional communication** between components (Activity/Fragment) and Services. In this media player app, it creates a bridge between the Flutter Activity and the background MediaPlayerService.

```kotlin
private val serviceConnection = object : ServiceConnection {
    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        // 🔗 Connection established - can now control media playback
        val binder = service as MediaPlayerService.LocalBinder
        mediaPlayerService = binder.getService()
        serviceBound = true
        
        // Handle any pending operations queued before service was ready
        if (pendingPlay && pendingUrl != null) {
            mediaPlayerService?.setAudioUrl(pendingUrl!!)
            mediaPlayerService?.startPlayback()
            pendingPlay = false
            pendingUrl = null
        }
    }
    
    override fun onServiceDisconnected(name: ComponentName?) {
        // 🔌 Connection lost - cleanup references
        serviceBound = false
        mediaPlayerService = null
    }
}
```

### Connection Lifecycle

```
┌─────────────────┐    bindService()     ┌─────────────────┐
│   MainActivity  │─────────────────────▶│ MediaPlayerService│
│                 │                      │                 │
│   ServiceConnection                    │   onBind()      │
│   ├─onServiceConnected() ◀─────────────┤   returns IBinder│
│   │  • Get service reference           │                 │
│   │  • Set serviceBound = true         │   [Connected]   │
│   │  • Handle pending operations       │   • Audio plays │
│   │                                    │   • Notification │
│   ├─onServiceDisconnected() ◀──────────┤                 │
│   │  • serviceBound = false            │   [Cleanup]     │
│   │  • mediaPlayerService = null       │                 │
└─────────────────┘                      └─────────────────┘
```

## 🎯 Key Components

### 1. **MainActivity.kt** - Service Client

The main Flutter activity that binds to and communicates with the MediaPlayerService.

#### Method Channel Handler
```kotlin
private val methodChannel = "com.tcaiado.media_flutter_native_sample/media_player"

private fun handleMethodCall(call: MethodCall, result: MethodChannel.Result) {
    when (call.method) {
        "playAudio" -> {
            val url = call.argument<String>("url")
            if (url != null) {
                playAudio(url)
                result.success(true)
            }
        }
        "pauseAudio" -> {
            pauseAudio()
            result.success(true)
        }
        "isPlaying" -> {
            result.success(isPlaying())
        }
    }
}
```

#### Service Binding Management
```kotlin
override fun onStart() {
    super.onStart()
    val intent = Intent(this, MediaPlayerService::class.java)
    bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
}

override fun onStop() {
    super.onStop()
    if (serviceBound) {
        unbindService(serviceConnection)
        serviceBound = false
    }
}
```

#### Pending Operations Pattern
```kotlin
private var pendingPlay = false
private var pendingUrl: String? = null

private fun playAudio(url: String) {
    if (serviceBound && mediaPlayerService != null) {
        // Service ready - play immediately
        mediaPlayerService?.setAudioUrl(url)
        mediaPlayerService?.startPlayback()
    } else {
        // Service not ready - queue the operation
        pendingUrl = url
        pendingPlay = true
        // Will be handled in onServiceConnected()
    }
}
```

### 2. **MediaPlayerService.kt** - Foreground Service

Background service that handles actual media playback and maintains foreground status.

#### LocalBinder Implementation
```kotlin
inner class LocalBinder : Binder() {
    fun getService(): MediaPlayerService = this@MediaPlayerService
}

override fun onBind(intent: Intent): IBinder {
    return LocalBinder()
}
```

#### Foreground Service Setup
```kotlin
private fun startForegroundService() {
    val notification = createNotification()
    startForeground(NOTIFICATION_ID, notification)
}

private fun createNotification(): Notification {
    return NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("Media Player")
        .setContentText("Playing audio...")
        .setSmallIcon(android.R.drawable.ic_media_play)
        .build()
}
```

#### MediaPlayer Integration
```kotlin
private var mediaPlayer: MediaPlayer? = null

fun setAudioUrl(url: String) {
    mediaPlayer?.release()
    mediaPlayer = MediaPlayer().apply {
        setDataSource(url)
        prepareAsync()
        setOnPreparedListener { startPlayback() }
    }
}

fun startPlayback() {
    mediaPlayer?.start()
    startForegroundService()
}
```

## 🔄 Communication Flow

### 1. **Flutter → Native → Service**
```
Flutter UI
    ↓ MethodChannel.invokeMethod('playAudio')
MainActivity.handleMethodCall()
    ↓ serviceConnection.playAudio()
MediaPlayerService.setAudioUrl() + startPlayback()
    ↓ MediaPlayer.start()
Audio Playback + Notification
```

### 2. **Service → Native → Flutter**
```
MediaPlayerService (status change)
    ↓ Direct method call
MainActivity.isPlaying()
    ↓ MethodChannel.Result
Flutter UI (status update)
```

## 🎯 Why Use ServiceConnection for Media?

### ✅ **Benefits**

#### **Background Continuity**
- Audio continues when user switches apps
- Survives configuration changes (screen rotation)
- Maintains playback during navigation

#### **Resource Management**
- Android manages service lifecycle automatically
- Service starts only when needed
- Automatic cleanup when no clients bound

#### **Real-time Communication**
- Direct method calls to service
- Immediate status updates
- Efficient compared to broadcast receivers

#### **Process Isolation**
- Service can run in separate process if needed
- Crash in UI doesn't stop audio playback
- Better memory management

### 🎵 **Media-Specific Advantages**

1. **Persistent Playback**: Audio continues in background
2. **Notification Control**: Media controls in notification panel
3. **Audio Focus**: Proper handling of phone calls, other apps
4. **Battery Optimization**: Foreground service priority

## 🏛️ Android System Integration

### Permissions (AndroidManifest.xml)
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.INTERNET" />

<service
    android:name=".MediaPlayerService"
    android:enabled="true"
    android:exported="false" />
```

### Service Lifecycle States
```
Service States:
┌─────────────┐    bindService()    ┌─────────────┐
│   UNBOUND   │ ──────────────────▶ │   BINDING   │
└─────────────┘                     └─────────────┘
                                            │
                                    onServiceConnected()
                                            ▼
┌─────────────┐   unbindService()   ┌─────────────┐
│  UNBOUND    │ ◀────────────────── │    BOUND    │
│ (cleaned)   │                     │ (active)    │
└─────────────┘                     └─────────────┘
```

## 🛠️ Alternative Communication Patterns

| Pattern | Use Case | Communication | Lifecycle |
|---------|----------|---------------|-----------|
| **Bound Service** ⭐ | Direct control needed | IBinder interface | Tied to client |
| **Started Service** | Fire-and-forget tasks | Broadcasts/Notifications | Independent |
| **IntentService** | Sequential background tasks | Results via broadcasts | Auto-stops |
| **JobScheduler** | Deferred/scheduled work | Job completion callbacks | System managed |

*⭐ = Used in this project*

## 📋 Best Practices

### ✅ **Do's**
- Always check `serviceBound` before calling service methods
- Handle `onServiceDisconnected()` for cleanup
- Use pending operations for race conditions
- Unbind services in `onStop()` or `onDestroy()`
- Implement proper error handling for service calls

### ❌ **Don'ts**
- Don't call service methods without checking connection
- Don't forget to unbind services (memory leaks)
- Don't assume service is immediately available after `bindService()`
- Don't bind/unbind frequently (performance impact)

## 🚨 Error Handling

### Safe Service Calls
```kotlin
private fun safeServiceCall(action: (MediaPlayerService) -> Unit) {
    if (serviceBound && mediaPlayerService != null) {
        try {
            action(mediaPlayerService!!)
        } catch (e: Exception) {
            Log.e("MainActivity", "Service call failed", e)
            // Handle service communication errors
        }
    } else {
        Log.w("MainActivity", "Service not bound, operation skipped")
        // Queue operation or show user feedback
    }
}

// Usage
safeServiceCall { service ->
    service.setAudioUrl(url)
    service.startPlayback()
}
```

### Service Disconnection Handling
```kotlin
override fun onServiceDisconnected(name: ComponentName?) {
    Log.w("MainActivity", "Service disconnected unexpectedly")
    serviceBound = false
    mediaPlayerService = null
    
    // Optionally attempt reconnection
    Handler(Looper.getMainLooper()).postDelayed({
        if (!serviceBound) {
            val intent = Intent(this@MainActivity, MediaPlayerService::class.java)
            bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
    }, 1000)
}
```

## 🔧 Development & Testing

### Testing Service Binding
1. **Background Test**: Minimize app and verify audio continues
2. **Rotation Test**: Rotate device during playback
3. **Memory Test**: Monitor for service binding leaks
4. **Connection Test**: Test rapid bind/unbind scenarios

### Debugging Tools
```kotlin
// Add logging to track service state
private fun logServiceState(operation: String) {
    Log.d("ServiceBinding", "$operation - Bound: $serviceBound, Service: ${mediaPlayerService != null}")
}
```

### Common Issues
- **Memory Leaks**: Forgetting to unbind services
- **Race Conditions**: Calling service before connection established
- **Service Crashes**: Not handling service disconnection
- **Performance**: Frequent binding/unbinding operations

This ServiceConnection pattern ensures **reliable communication** between your Flutter UI and the Android MediaPlayer service, enabling seamless background audio playback with proper lifecycle management in the Android ecosystem.
