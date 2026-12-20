# Uga Chat

A WhatsApp-style chat app for Android, built with Kotlin and Jetpack Compose Material 3. It includes Firebase email/password authentication, a conversation list, one-to-one message screens, and a user profile. Messages are stored in Firebase Realtime Database and update live on connected devices; the conversation list remains a set of sample chats.

## Build

Requires JDK 17 and Android SDK 34. Build a debug APK with Gradle 8.7:

```sh
gradle assembleDebug --no-daemon
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The Android build workflow runs this command for pushes to `main`, pull requests targeting `main`, and manual dispatch, then uploads the APK as an artifact.

The app requires the Firebase project configuration in `app/google-services.json`, with Email/Password enabled in Firebase Authentication and Realtime Database provisioned. Enable Firebase Storage to use image messaging. Configure database and Storage security rules to restrict access to authenticated users and the intended chat participants.
