# Keep JNI native bridge methods and serialization models
-keep class com.example.engine.tinyasr.TinyAsrNativeBridge { *; }
-keep class com.example.engine.tinyasr.TinyAsrNativeBridge$* { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
