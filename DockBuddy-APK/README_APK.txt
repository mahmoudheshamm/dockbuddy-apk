DockBuddy Android APK Package (Tablet Dock Edition)
====================================================

1. Character:
   - Modest chic pixel-art girl with hijab, modest jacket with pink accents, and midi skirt (www/buddy_girl.png).

2. Always-On Tablet Dock Support:
   - Foreground Service (DockBuddyKeepAliveService) with START_STICKY and notification channel so Android keeps it alive on the tablet dock.
   - BootReceiver to re-start service after tablet reboot.
   - Overlay permission prompt (SYSTEM_ALERT_WINDOW) to stay visible above other apps on the tablet.

3. Building the APK on your Windows PC:
   - Open the `android` folder in Android Studio (or build via Gradle).
   - Run: gradlew assembleDebug
   - Output APK location: android/app/build/outputs/apk/debug/app-debug.apk
   - Copy `app-debug.apk` to your tablet and install it.
