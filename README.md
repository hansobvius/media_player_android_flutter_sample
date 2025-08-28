# Flutter Native Media Player Sample

A Flutter application that demonstrates audio playback using platform channels to communicate with native Android code. This project showcases how to implement a media player with a foreground service on Android while maintaining a clean Flutter UI.

## Overview

This proof of concept (POC) demonstrates:
- **Flutter-to-Native Communication**: Using method channels to bridge Flutter and native Android code
- **Android Foreground Service**: Background audio playback with persistent notification
- **Service Binding**: Proper lifecycle management between Flutter Activity and Android Service
- **Modern UI**: Clean Material Design 3 interface with real-time playback status

## Features

- ▶️ **Audio Playback**: Stream audio from remote URLs
- ⏸️ **Pause/Resume**: Full playback control with state management  
- 🔔 **Notification**: Persistent notification during playback
- 📱 **Modern UI**: Material Design 3 with responsive controls
- 🔄 **Real-time Status**: Live playback state indicators
- 🎵 **Background Play**: Continues playing when app is minimized

## Architecture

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
                                        │   (Kotlin)       │
                                        └──────────────────┘
```

### Components

**Flutter Layer (`lib/main.dart`)**
- UI components with play/pause controls
- Method channel communication (`com.tcaiado.media_flutter_native_sample/media_player`)
- State management for playback status

**Native Android Layer**
- **`MainActivity.kt`**: Handles method channel calls and service lifecycle
- **`MediaPlayerService.kt`**: Foreground service managing MediaPlayer and notifications

## Getting Started

### Prerequisites

- Flutter SDK (3.6.0 or higher)
- Android Studio with Android SDK
- Android device or emulator (API level 21+)

### Installation

1. **Clone the repository**
   ```bash
   git clone <repository-url>
   cd media_flutter_native_sample
   ```

2. **Install dependencies**
   ```bash
   flutter pub get
   ```

3. **Run the application**
   ```bash
   flutter run
   ```

## Technical Implementation

### Method Channel Communication

The app uses Flutter's method channels for bidirectional communication:

```dart
static const _platform = MethodChannel('com.tcaiado.media_flutter_native_sample/media_player');

// Play audio
await _platform.invokeMethod('playAudio', {'url': audioUrl});

// Pause audio  
await _platform.invokeMethod('pauseAudio');

// Check playing status
final bool isPlaying = await _platform.invokeMethod('isPlaying');
```

### Android Service Architecture

- **Foreground Service**: Ensures audio continues playing in background
- **Service Binding**: Allows direct communication between Activity and Service
- **Notification Management**: Shows persistent notification during playback
- **MediaPlayer Integration**: Handles actual audio streaming and playback

### Supported Operations

| Method | Parameters | Description |
|--------|------------|-------------|
| `playAudio` | `{url: String}` | Start audio playback from URL |
| `pauseAudio` | None | Pause current playback |
| `isPlaying` | None | Get current playback status |

## Sample Audio

The app demonstrates playback using the "Big Buck Bunny" sample video:
- **URL**: `https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4`
- **Type**: MP4 video (audio track extracted)
- **Source**: Google's Common Data Storage

## Development Notes

### Android Permissions

The app requires these permissions (automatically added):
- `FOREGROUND_SERVICE`: For background playback
- `INTERNET`: For streaming remote audio

### Testing

- Test on physical device for best audio performance
- Verify background playback by minimizing the app
- Check notification behavior during playback

## Contributing

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Commit your changes (`git commit -m 'Add amazing feature'`)
4. Push to the branch (`git push origin feature/amazing-feature`)
5. Open a Pull Request

## License

This project is for educational and demonstration purposes.
