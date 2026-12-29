# Keep JNI bridge intact under R8 minification
-keep class com.petanda.app.rust.PetandaNative { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-keepattributes Signature,InnerClasses,EnclosingMethod
