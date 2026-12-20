# Uga Chat

A WhatsApp-style demo chat app for Android, built with Kotlin and Jetpack Compose Material 3. It includes email/password login and registration screens, a conversation list, one-to-one message screens, and a user profile. The demo uses in-memory sample conversations and messages, so it works immediately without a backend and can later be connected to Firebase.

## Build

Requires JDK 17 and Android SDK 34. Build a debug APK with Gradle 8.7:

```sh
gradle assembleDebug --no-daemon
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The Android build workflow runs this command for pushes to `main`, pull requests targeting `main`, and manual dispatch, then uploads the APK as an artifact.

Login is demo-only: enter an email containing `@` and a password with at least six characters. Registration also requires a display name.
