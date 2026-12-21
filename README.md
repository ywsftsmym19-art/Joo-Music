# Joo Music

The repository contains the mobile-friendly web demo and a native Android app.

The Android app lets you choose audio files stored on your phone, play them in a
background media service, and shows a green live spectrum over other apps. The
overlay and playback service stop when the app is dismissed from Android's
recent-apps screen.

Embedded album artwork is extracted from selected audio files and shown in the
playlist, mini-player, full player, and media notification. Files without
embedded artwork use the built-in cover fallback.

On first use, Android asks for permission to display the spectrum over other
apps, analyze the app's playback audio, and show media controls in notifications.
The app does not save or upload audio.

## Get the Android APK

Open the repository's **Actions** tab, select **Build Android APK**, and run the
workflow. Download the `joo-music-android-debug` artifact from the completed
run, extract `app-debug.apk`, and install it on the phone.

## Build locally

Install JDK 17, Gradle 8.9, and Android SDK platform/build tools 35, then run:

```sh
gradle --no-daemon -p android :app:assembleDebug
```
