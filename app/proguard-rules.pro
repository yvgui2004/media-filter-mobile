# Keep MediaPipe native classes and TFLite runtime.
-keep class com.google.mediapipe.** { *; }
-keep class org.tensorflow.lite.** { *; }

# Keep FFmpegKit / smart-exception entry points.
-keep class com.arthenica.ffmpegkit.** { *; }
-keep class com.arthenica.smartexception.** { *; }
