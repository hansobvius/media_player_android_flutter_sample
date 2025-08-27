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

  @override
  void initState() {
    super.initState();
    _checkPlayingStatus();
  }

  Future<void> _playAudio() async {
    setState(() {
      isLoading = true;
    });
    
    try {
      await _platform.invokeMethod('playAudio', {'url': _videoUrl});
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

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: const Color(0xFFF5F5F5),
      body: SafeArea(
        child: Column(
          children: [
            // Status bar area
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  const Text(
                    '7:09',
                    style: TextStyle(
                      fontSize: 14,
                      fontWeight: FontWeight.w500,
                    ),
                  ),
                  Row(
                    children: [
                      Container(
                        width: 18,
                        height: 18,
                        decoration: const BoxDecoration(
                          color: Colors.black,
                          shape: BoxShape.circle,
                        ),
                      ),
                    ],
                  ),
                  Row(
                    children: [
                      const Icon(Icons.signal_cellular_4_bar, size: 16),
                      const SizedBox(width: 4),
                      const Icon(Icons.wifi, size: 16),
                      const SizedBox(width: 4),
                      const Icon(Icons.battery_full, size: 16),
                    ],
                  ),
                ],
              ),
            ),

            // Main content area (empty space)
            const Expanded(child: SizedBox()),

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

            // Bottom indicator
            Container(
              margin: const EdgeInsets.only(bottom: 16),
              width: 134,
              height: 5,
              decoration: BoxDecoration(
                color: Colors.black,
                borderRadius: BorderRadius.circular(2.5),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
