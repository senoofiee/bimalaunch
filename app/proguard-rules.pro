# Keep @JavascriptInterface methods accessible to the WebView JavaScript bridge.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep kotlinx.serialization serializers and models intact under R8 minification.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.ren42377.bimalaunch.ai.chat.**$$serializer { *; }
-keepclassmembers class com.ren42377.bimalaunch.ai.chat.** { *** Companion; }
-keepclasseswithmembers class com.ren42377.bimalaunch.ai.chat.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class com.ren42377.bimalaunch.ai.chat.MessageSegment { *; }
-keep class com.ren42377.bimalaunch.ai.chat.MessageSegment$* { *; }

# Keep LiteRT / TFLite classes and GPU delegate reflection targets intact under R8.
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.gpu.**
