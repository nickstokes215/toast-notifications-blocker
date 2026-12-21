-keep class ru.nickstokes215.toastnotificationsblocker.xposed.** { *; }
-keep class ru.nickstokes215.toastnotificationsblocker.ipc.** { *; }
-keep class ru.nickstokes215.toastnotificationsblocker.model.** { *; }
-keep class ru.nickstokes215.toastnotificationsblocker.engine.** { *; }
-keep class ru.nickstokes215.toastnotificationsblocker.codec.** { *; }
-keepclassmembers class * {
    @de.robv.android.xposed.* <methods>;
}
