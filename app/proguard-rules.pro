# Compose, AndroidX and Media3 ship their own consumer rules.

# The MP3 encoder is reached through a stand-in for javax.sound's AudioFormat (see src/main/java/javax/sound).
# It cannot be exercised in unit tests on a device-less build, so keep both exactly as written.
# Only in editions that include the audio tool, so others do not carry the encoder.
-if class app.ultimate.audio.engine.AudioConverter
-keep class de.sciss.jump3r.** { *; }
-if class app.ultimate.audio.engine.AudioConverter
-keep class javax.sound.** { *; }
-dontwarn javax.sound.**

# Termux's terminal starts the shell through JNI; the native library looks these up by name.
-keep class com.termux.terminal.JNI { *; }

# Crash reports (About › Recent crashes) should say where in Ultimate a crash happened. Keep Ultimate's own class and
# method names and line numbers; everything is still shrunk and optimised, only these names stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepnames class app.ultimate.** { *; }

# Camera calibration (full editions): created by name, so keep its constructor; MediaPipe calls into its Java classes
# from native code and reads protobuf messages reflectively, so keep those whole. Harmless where they are absent.
-keep class app.ultimate.vision.HandCalibrationTool { public <init>(app.ultimate.UltimateApp); }
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
# MediaPipe's library also ships AutoValue's annotation processor, which refers to the Java compiler's javax.lang.model
# API. None of it runs on a phone; tell R8 so.
-dontwarn javax.lang.model.**
-dontwarn autovalue.shaded.**
-dontwarn com.google.auto.value.**
-keep class app.ultimate.vision.AirTool { public <init>(app.ultimate.UltimateApp); }
# Room scan (Ultimate+): created by name; ARCore is called from native code.
-keep class app.ultimate.room.RoomScanTool { public <init>(app.ultimate.UltimateApp); }
# World Scan (Ultimate+): created by name, like Room scan.
-keep class app.ultimate.worldscan.WorldScanTool { public <init>(app.ultimate.UltimateApp); }
-keep class com.google.ar.** { *; }
# MediaPipe logs through Flogger, which finds its backend by class name (DefaultPlatform); renamed by R8, the first
# logger fails in its static initialiser and MediaPipe reports ExceptionInInitializerError (seen on a Fold, 1.62.1).
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**
-dontwarn org.checkerframework.**
# MediaPipe reports usage statistics (which task ran, how fast; no images) to Google through datatransport. Ultimate
# promises nothing leaves the phone, so every call that would send them is removed from the app at build time.
-assumenosideeffects interface com.google.mediapipe.tasks.core.logging.LoggingClient { void logEvent(...); }
-assumenosideeffects class com.google.mediapipe.tasks.core.logging.RemoteLoggingClient { void logEvent(...); }
-assumenosideeffects class com.google.mediapipe.tasks.core.logging.TasksStatsProtoLogger { void log*(...); void record*(...); }
# Tools loaded by name, kept explicitly like the others (R8 also recognises the Class.forName constants).
-keep class app.ultimate.vision.TeachEchoTool { public <init>(app.ultimate.UltimateApp); }
-keep class app.ultimate.whisper.WhisperTool { public <init>(app.ultimate.UltimateApp); }
-keep class app.ultimate.room.RoomEyesTool { public <init>(app.ultimate.UltimateApp); }
-keep class app.ultimate.watch.WatchTool { public <init>(app.ultimate.UltimateApp); }

# Started by name, only in Ultimate+: looks for a new version when you allow it.
-keep class app.ultimate.files.UpdateFetchWorker { *; }

# Alfie's brain (the library ships no rules): its native code reaches these by name.
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn kotlin.reflect.**
-keep class app.ultimate.alfie.Brain { public <init>(); }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }

# The Health screen's camera workout counter registers itself by name.
-keep class app.ultimate.vision.WorkoutCameraInstall { *; }

# WebRTC is reached from native code, so its classes must not be renamed or removed.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# The voice engine: its native code calls into its Java classes by name. Harmless where it is absent.
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Scan and PDF: made by name, as it is only in the two full editions. PDFBox finds its parts by name.
-keep class app.ultimate.paper.PaperTool { public <init>(); }
-keep class app.ultimate.cutout.CutTool { public <init>(); }
-keep class app.ultimate.qr.QrTool { public <init>(); }
-keep class app.ultimate.fix.FixTool { public <init>(); }
-keep class app.ultimate.gif.GifTool { public <init>(); }
-keep class app.ultimate.pitch.PitchTool { public <init>(); }
-keep class app.ultimate.stir.StirTool { public <init>(); }
-keep class app.ultimate.inlight.LightTool { public <init>(); }
-keep class app.ultimate.speech.TinyEars { public <init>(); }
-keep class app.ultimate.speech.TinyAsrNative { *; }
-keep class app.ultimate.morse.MorseTool { public <init>(); }
-keep class app.ultimate.talk.WalkieTool { public <init>(...); }
-keep class app.ultimate.plate.PlateTool { public <init>(); }
-keep class app.ultimate.strings.StringsTool { public <init>(); }
-keep class app.ultimate.skate.SkateTool { public <init>(); }
-keep class app.ultimate.blades.BladesTool { public <init>(); }
-keepclassmembers class app.ultimate.blades.BladesLink { @android.webkit.JavascriptInterface <methods>; }
-keep class app.ultimate.glass.GlassTool { public <init>(); }
-keepclassmembers class app.ultimate.glass.GlassLink { @android.webkit.JavascriptInterface <methods>; }
-keep class app.ultimate.karaoke.KaraokeTool { public <init>(); }
-keep class app.ultimate.models.ModelsTool { public <init>(); }
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-keep class com.tom_roush.pdfbox.filter.** { *; }
-dontwarn com.gemalto.jp2.**

-keep class app.ultimate.sessions.SessionTool { public <init>(); }
