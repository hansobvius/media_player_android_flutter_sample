import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void main() {
  runApp(const MyApp());
}

class MyApp extends StatelessWidget {
  const MyApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Audio Player POC',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.deepPurple),
        useMaterial3: true,
      ),
      home: const AudioPlayerScreen(),
      debugShowCheckedModeBanner: false,
    );
  }
}

class AudioPlayerScreen extends StatefulWidget {
  const AudioPlayerScreen({super.key});

  @override
  State<AudioPlayerScreen> createState() => _AudioPlayerScreenState();
}

class _AudioPlayerScreenState extends State<AudioPlayerScreen> with WidgetsBindingObserver {
  static const _platform = MethodChannel('com.tcaiado.media_flutter_native_sample/media_player');
  static const _videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4";
  bool isPlaying = false;
  bool isLoading = false;
  bool _wasPlayingBeforeBackground = false;
  String? _lastError;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _initializeLifecycleValidation();
    _restorePersistedState();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    super.didChangeAppLifecycleState(state);
    _handleAppLifecycleChange(state);
  }

  Future<void> _initializeLifecycleValidation() async {
    try {
      // Set up platform method call handlers for lifecycle events
      _platform.setMethodCallHandler(_handleNativeMethodCalls);
    } catch (e) {
      debugPrint("Failed to initialize lifecycle validation: $e");
      _setError("Lifecycle initialization failed: $e");
    }
  }

  Future<void> _handleNativeMethodCalls(MethodCall call) async {
    switch (call.method) {
      case 'onAudioFocusLost':
        _handleAudioFocusLost();
        break;
      case 'onAudioFocusGained':
        _handleAudioFocusGained();
        break;
      case 'onServiceDisconnected':
        _handleServiceDisconnected();
        break;
      case 'onPlaybackError':
        final error = call.arguments as String?;
        _handlePlaybackError(error ?? 'Unknown playback error');
        break;
      default:
        debugPrint('Unknown method call from native: ${call.method}');
    }
  }

  void _handleAppLifecycleChange(AppLifecycleState state) {
    debugPrint('App lifecycle state changed to: $state');
    
    switch (state) {
      case AppLifecycleState.paused:
        // App is going to background
        _wasPlayingBeforeBackground = isPlaying;
        _persistCurrentState(); // Persist state before backgrounding
        if (isPlaying) {
          debugPrint('App backgrounded while playing - pausing playback');
          _pauseAudio();
        }
        break;
      case AppLifecycleState.resumed:
        // App is coming to foreground
        _checkPlayingStatus();
        if (_wasPlayingBeforeBackground && !isPlaying) {
          debugPrint('App resumed - restoring playback');
          Future.delayed(const Duration(milliseconds: 500), () {
            _playAudio();
          });
        }
        _wasPlayingBeforeBackground = false;
        break;
      case AppLifecycleState.detached:
        // App is being terminated
        if (isPlaying) {
          _pauseAudio();
        }
        break;
      default:
        break;
    }
  }

  void _handleAudioFocusLost() {
    debugPrint('Audio focus lost - pausing playback');
    if (isPlaying) {
      _pauseAudio();
    }
  }

  void _handleAudioFocusGained() {
    debugPrint('Audio focus gained');
    // Don't automatically resume - let user decide
  }

  void _handleServiceDisconnected() {
    debugPrint('Media service disconnected');
    setState(() {
      isPlaying = false;
      isLoading = false;
    });
    _setError('Media service disconnected');
  }

  void _handlePlaybackError(String error) {
    debugPrint('Playback error: $error');
    setState(() {
      isPlaying = false;
      isLoading = false;
    });
    _setError('Playback error: $error');
  }

  void _setError(String error) {
    setState(() {
      _lastError = error;
    });
    // Clear error after 5 seconds
    Future.delayed(const Duration(seconds: 5), () {
      if (mounted) {
        setState(() {
          _lastError = null;
        });
      }
    });
  }

  Future<void> _restorePersistedState() async {
    try {
      // Get persisted state from native side
      final Map<String, dynamic>? state = await _platform.invokeMethod('getPersistedState');
      
      if (state != null) {
        final bool wasPlaying = state['wasPlaying'] as bool? ?? false;
        final String? url = state['url'] as String?;
        final int? position = state['position'] as int?;
        
        if (wasPlaying && url != null) {
          debugPrint('Restoring playback state: url=$url, position=$position');
          // Give the app some time to fully initialize before restoring playback
          Future.delayed(const Duration(milliseconds: 1000), () async {
            if (mounted && !isPlaying) {
              await _playAudio();
              if (position != null && position > 0) {
                // Restore playback position
                await _platform.invokeMethod('seekTo', {'position': position});
              }
            }
          });
        }
      }
      
      // Always check current status regardless of persistence
      _checkPlayingStatus();
    } catch (e) {
      debugPrint('Failed to restore persisted state: $e');
      _checkPlayingStatus();
    }
  }

  Future<void> _persistCurrentState() async {
    try {
      final int currentPosition = await _platform.invokeMethod('currentProgression') ?? 0;
      
      await _platform.invokeMethod('persistState', {
        'wasPlaying': isPlaying,
        'url': _videoUrl,
        'position': currentPosition,
      });
      
      debugPrint('Persisted state: playing=$isPlaying, position=$currentPosition');
    } catch (e) {
      debugPrint('Failed to persist state: $e');
    }
  }

  Future<void> _playAudio() async {
    if (isLoading) {
      debugPrint('Play audio called while already loading');
      return;
    }

    setState(() {
      isLoading = true;
      _lastError = null;
    });
    
    try {
      // Validate service state before attempting to play
      final bool serviceValid = await _validateServiceState();
      if (!serviceValid) {
        throw PlatformException(
          code: 'SERVICE_INVALID',
          message: 'Media service is not in a valid state',
        );
      }

      await _platform.invokeMethod('playAudio', {'url': _videoUrl});
      setState(() {
        isPlaying = true;
        isLoading = false;
      });
      debugPrint('Audio playback started successfully');
    } on PlatformException catch (e) {
      debugPrint("Failed to play audio: '${e.message}'");
      _setError("Failed to play audio: ${e.message}");
      setState(() {
        isLoading = false;
        isPlaying = false;
      });
    } catch (e) {
      debugPrint("Unexpected error during playback: $e");
      _setError("Unexpected error: $e");
      setState(() {
        isLoading = false;
        isPlaying = false;
      });
    }
  }

  Future<void> _pauseAudio() async {
    if (isLoading) {
      debugPrint('Pause audio called while already loading');
      return;
    }

    setState(() {
      isLoading = true;
      _lastError = null;
    });
    
    try {
      await _platform.invokeMethod('pauseAudio');
      setState(() {
        isPlaying = false;
        isLoading = false;
      });
      debugPrint('Audio playback paused successfully');
    } on PlatformException catch (e) {
      debugPrint("Failed to pause audio: '${e.message}'");
      _setError("Failed to pause audio: ${e.message}");
      setState(() {
        isLoading = false;
      });
    } catch (e) {
      debugPrint("Unexpected error during pause: $e");
      _setError("Unexpected error: $e");
      setState(() {
        isLoading = false;
      });
    }
  }

  Future<bool> _validateServiceState() async {
    try {
      // Check if we can communicate with the service
      await _platform.invokeMethod('validateServiceState');
      return true;
    } on PlatformException catch (e) {
      debugPrint("Service validation failed: ${e.message}");
      return false;
    } catch (e) {
      debugPrint("Service validation error: $e");
      return false;
    }
  }

  Future<void> _checkPlayingStatus() async {
    try {
      final bool playing = await _platform.invokeMethod('isPlaying');
      setState(() {
        isPlaying = playing;
      });
    } on PlatformException catch (e) {
      debugPrint("Failed to get playing status: '${e.message}'");
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: const Color(0xFFF5F5F5),
      body: SafeArea(
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [

            // Bottom audio player card
            Container(
              margin: const EdgeInsets.all(16),
              padding: const EdgeInsets.all(20),
              decoration: BoxDecoration(
                color: Colors.white,
                borderRadius: BorderRadius.circular(16),
                boxShadow: [
                  BoxShadow(
                    color: Colors.black.withValues(alpha: 0.1),
                    blurRadius: 10,
                    offset: const Offset(0, 4),
                  ),
                ],
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  // Title
                  const Text(
                    'Audio Player POC',
                    style: TextStyle(
                      fontSize: 18,
                      fontWeight: FontWeight.w600,
                      color: Colors.black,
                    ),
                  ),
                  const SizedBox(height: 4),

                  // Subtitle
                  const Text(
                    'Big Buck Bunny',
                    style: TextStyle(
                      fontSize: 14,
                      color: Colors.grey,
                    ),
                  ),
                  const SizedBox(height: 12),

                  // Status indicator
                  Row(
                    children: [
                      Container(
                        width: 8,
                        height: 8,
                        decoration: const BoxDecoration(
                          color: Colors.orange,
                          shape: BoxShape.circle,
                        ),
                      ),
                      const SizedBox(width: 8),
                      Text(
                        isPlaying ? 'Playing' : 'Paused',
                        style: const TextStyle(
                          fontSize: 12,
                          color: Colors.grey,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 16),

                  // Error message display
                  if (_lastError != null)
                    Container(
                      padding: const EdgeInsets.all(12),
                      margin: const EdgeInsets.only(bottom: 16),
                      decoration: BoxDecoration(
                        color: Colors.red.withValues(alpha: 0.1),
                        borderRadius: BorderRadius.circular(8),
                        border: Border.all(color: Colors.red.withValues(alpha: 0.3)),
                      ),
                      child: Row(
                        children: [
                          Icon(
                            Icons.error_outline,
                            color: Colors.red[700],
                            size: 16,
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text(
                              _lastError!,
                              style: TextStyle(
                                color: Colors.red[700],
                                fontSize: 12,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),

                  // Control buttons
                  Row(
                    children: [
                      // Play button
                      Expanded(
                        child: GestureDetector(
                          onTap: isLoading ? null : _playAudio,
                          child: Container(
                            padding: const EdgeInsets.symmetric(vertical: 12),
                            decoration: BoxDecoration(
                              color: isPlaying
                                  ? const Color(0xFF3A3A5C)
                                  : Colors.grey[200],
                              borderRadius: BorderRadius.circular(8),
                            ),
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.center,
                              children: [
                                if (isLoading && !isPlaying)
                                  const SizedBox(
                                    width: 16,
                                    height: 16,
                                    child: CircularProgressIndicator(
                                      strokeWidth: 2,
                                      valueColor: AlwaysStoppedAnimation<Color>(Colors.white),
                                    ),
                                  )
                                else
                                  Icon(
                                    Icons.play_arrow,
                                    color: isPlaying
                                        ? Colors.white
                                        : Colors.grey[600],
                                    size: 20,
                                  ),
                                const SizedBox(width: 8),
                                Text(
                                  'Play',
                                  style: TextStyle(
                                    color: isPlaying
                                        ? Colors.white
                                        : Colors.grey[600],
                                    fontWeight: FontWeight.w500,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(width: 12),

                      // Pause button
                      Expanded(
                        child: GestureDetector(
                          onTap: isLoading ? null : _pauseAudio,
                          child: Container(
                            padding: const EdgeInsets.symmetric(vertical: 12),
                            decoration: BoxDecoration(
                              color: !isPlaying
                                  ? const Color(0xFF3A3A5C)
                                  : Colors.grey[200],
                              borderRadius: BorderRadius.circular(8),
                            ),
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.center,
                              children: [
                                if (isLoading && isPlaying)
                                  const SizedBox(
                                    width: 16,
                                    height: 16,
                                    child: CircularProgressIndicator(
                                      strokeWidth: 2,
                                      valueColor: AlwaysStoppedAnimation<Color>(Colors.white),
                                    ),
                                  )
                                else
                                  Icon(
                                    Icons.pause,
                                    color: !isPlaying
                                        ? Colors.white
                                        : Colors.grey[600],
                                    size: 20,
                                  ),
                                const SizedBox(width: 8),
                                Text(
                                  'Pause',
                                  style: TextStyle(
                                    color: !isPlaying
                                        ? Colors.white
                                        : Colors.grey[600],
                                    fontWeight: FontWeight.w500,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
