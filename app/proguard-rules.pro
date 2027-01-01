# TribeTalk ProGuard / R8 Rules
# Note: minifyEnabled is currently false in build.gradle.kts; these rules prepare
# release builds when minification and signing are configured.

# Keep ONNX Runtime native bindings
-keep class ai.onnxruntime.** { *; }

# Keep JNI bridge data class used by optional tribetalk-native
-keep class org.tribetalk.core.NativePipeline { *; }
-keep class org.tribetalk.core.TranslationExchange { *; }

# Keep reflection-sensitive JSON / model specs if used
-keep class org.tribetalk.curriculum.spec.** { *; }
-keepattributes Signature, *Annotation*
