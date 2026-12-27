-keep class org.aeoncorex.torkforge.BuildConfig { *; }
-keep public class * extends androidx.appcompat.app.AppCompatActivity
-keep public class * extends android.app.Service
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-keep class com.google.android.material.** { *; }
-dontwarn com.google.android.material.**
-keepclasseswithmembernames class * {
    native <methods>;
}
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.stryker.terminal.** { *; }
-keep class com.stryker.neolang.** { *; }
-keep class de.mrapp.android.** { *; }
-dontwarn com.stryker.terminal.**
-dontwarn com.stryker.neolang.**
-keepclassmembers class * {
    @org.greenrobot.eventbus.Subscribe <methods>;
}
-keep enum org.greenrobot.eventbus.ThreadMode { *; }
-dontwarn org.greenrobot.eventbus.**
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**
-keep class com.jcraft.jsch.** { *; }
-keepclassmembers class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn okhttp3.**
-keep class okhttp3.** { *; }
-dontwarn okio.**
-keep class okio.** { *; }
