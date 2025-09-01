import 'dart:async';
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

class _AudioPlayerScreenState extends State<AudioPlayerScreen> {
  static const _platform = MethodChannel('com.tcaiado.media_flutter_native_sample/media_player');
  static const _videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4";
  bool isPlaying = false;
  bool isLoading = false;
  
  // Progress tracking variables
  double currentPosition = 0.0;
  double duration = 0.0;
  bool isUserDragging = false;
  Timer? _progressTimer;

  @override
  void initState() {
    super.initState();
    _checkPlayingStatus();
  }

  @override
  void dispose() {
    _progressTimer?.cancel();
    super.dispose();
  }

  Future<void> _playAudio() async {
    setState(() {
      isLoading = true;
    });
    
    try {
      await _platform.invokeMethod('playAudio', {'url': _videoUrl});
      // Try to get duration multiple times until MediaPlayer is ready
      await _waitForDuration();
      _startProgressTimer();
      setState(() {
        isPlaying = true;
        isLoading = false;
      });
    } on PlatformException catch (e) {
      debugPrint("Failed to play audio: '${e.message}'");
      setState(() {
        isLoading = false;
      });
    }
  }

  Future<void> _pauseAudio() async {
    setState(() {
      isLoading = true;
    });
    
    try {
      await _platform.invokeMethod('pauseAudio');
      _stopProgressTimer();
      setState(() {
        isPlaying = false;
        isLoading = false;
      });
    } on PlatformException catch (e) {
      debugPrint("Failed to pause audio: '${e.message}'");
      setState(() {
        isLoading = false;
      });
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

  Future<void> _getCurrentPosition() async {
    if (isUserDragging) return;
    
    try {
      final double position = await _platform.invokeMethod('getCurrentPosition');
      debugPrint("Flutter: Current position: ${position}s, Duration: ${duration}s");
      setState(() {
        currentPosition = position;
      });
    } on PlatformException catch (e) {
      debugPrint("Failed to get current position: '${e.message}'");
    }
  }

  Future<void> _getDuration() async {
    try {
      final double audioDuration = await _platform.invokeMethod('getDuration');
      debugPrint("Flutter: Got duration: ${audioDuration}s");
      setState(() {
        duration = audioDuration;
      });
    } on PlatformException catch (e) {
      debugPrint("Failed to get duration: '${e.message}'");
    }
  }

  Future<void> _waitForDuration() async {
    int attempts = 0;
    const maxAttempts = 10;
    
    while (attempts < maxAttempts) {
      await _getDuration();
      
      if (duration > 0) {
        debugPrint("Flutter: Duration obtained successfully: ${duration}s after ${attempts + 1} attempts");
        return;
      }
      
      attempts++;
      debugPrint("Flutter: Duration still 0, attempt $attempts/$maxAttempts, waiting...");
      await Future.delayed(Duration(milliseconds: 500 * attempts)); // Progressive delay
    }
    
    debugPrint("Flutter: Warning - Could not get duration after $maxAttempts attempts");
  }

  Future<void> _seekTo(double position) async {
    try {
      debugPrint("Flutter: Seeking to position: ${position}s");
      await _platform.invokeMethod('seekTo', {'position': position});
      setState(() {
        currentPosition = position;
      });
      debugPrint("Flutter: Seek completed to position: ${position}s");
    } on PlatformException catch (e) {
      debugPrint("Failed to seek: '${e.message}'");
    }
  }

  void _startProgressTimer() {
    _progressTimer?.cancel();
    _progressTimer = Timer.periodic(const Duration(milliseconds: 500), (timer) {
      if (isPlaying && !isUserDragging) {
        _getCurrentPosition();
      }
    });
  }

  void _stopProgressTimer() {
    _progressTimer?.cancel();
  }

  String _formatDuration(double seconds) {
    if (seconds.isNaN || seconds.isInfinite) return "0:00";
    
    final int minutes = (seconds / 60).floor();
    final int remainingSeconds = (seconds % 60).floor();
    return "$minutes:${remainingSeconds.toString().padLeft(2, '0')}";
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
                  const SizedBox(height: 16),

                  // Progress Slider
                  Column(
                    children: [
                      SliderTheme(
                        data: SliderTheme.of(context).copyWith(
                          trackHeight: 3,
                          thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 6),
                          overlayShape: const RoundSliderOverlayShape(overlayRadius: 12),
                          activeTrackColor: const Color(0xFF3A3A5C),
                          inactiveTrackColor: Colors.grey[300],
                          thumbColor: const Color(0xFF3A3A5C),
                          overlayColor: const Color(0xFF3A3A5C).withValues(alpha: 0.2),
                        ),
                        child: Slider(
                          value: duration > 0 ? (currentPosition / duration).clamp(0.0, 1.0) : 0.0,
                          onChanged: (value) {
                            debugPrint("Flutter: Slider dragging - value: $value, duration: $duration, newPosition: ${value * duration}");
                            setState(() {
                              isUserDragging = true;
                              currentPosition = value * duration;
                            });
                          },
                          onChangeEnd: (value) {
                            final newPosition = value * duration;
                            debugPrint("Flutter: Slider drag ended - seeking to: $newPosition");
                            _seekTo(newPosition);
                            setState(() {
                              isUserDragging = false;
                            });
                          },
                        ),
                      ),
                      const SizedBox(height: 8),
                      // Time labels
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Text(
                            _formatDuration(currentPosition),
                            style: const TextStyle(
                              fontSize: 12,
                              color: Colors.grey,
                            ),
                          ),
                          Text(
                            _formatDuration(duration),
                            style: const TextStyle(
                              fontSize: 12,
                              color: Colors.grey,
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                  const SizedBox(height: 16),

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
