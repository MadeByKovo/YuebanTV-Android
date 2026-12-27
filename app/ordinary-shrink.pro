# Remove unreachable code only. Retain class/member names and code shape for
# stack traces, framework callbacks, reflection and the existing internal release checks.
-dontobfuscate
-dontoptimize
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable

# Preserve the application and its plugin, ADB and streaming entry points.
-keep class local.yueban.** { *; }
-keep class com.limelight.** { *; }
-keep class org.cgutman.** { *; }
-keep class io.github.muntashirakon.** { *; }

# Preserve the complete playback, discovery, network and pairing libraries.
-keep class androidx.media3.** { *; }
-keep class androidx.recyclerview.widget.** { *; }
-keep class javax.jmdns.** { *; }
-keep class org.conscrypt.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class rikka.** { *; }
-keep class moe.shizuku.** { *; }

# jMDNS uses slf4j-api 1.7.36 without a logging backend, as in R13.
# LoggerFactory handles this optional binding's absence with its NOP logger.
-dontwarn org.slf4j.impl.StaticLoggerBinder
