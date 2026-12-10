# Spotify Ad Skipper

A native Android application that automatically detects and bypasses Spotify advertisements.

## Overview

Spotify Ad Skipper monitors Spotify notifications in the background. When an advertisement is detected, it closes Spotify, relaunches it, and sends a play intent - all automatically.

## Features

- **Automatic Ad Detection**: Monitors Spotify notifications for "Advertisement" (language specific keyword, configurable in the app)
- **Stops And Relauches Spotify**: Uses Shizuku to bypass Android 15 background launch restrictions
- **Preserves Foreground App**: Records and restores the current foreground app - no interruption if an ad is skipped 
- **Auto-Play**: Sends play intent after relaunch to resume playback
- **Battery Efficient**: Passive notification listener with zero CPU usage when idle
- **Privacy Focused**: No telemetry is transmitted. Statistics regard skipped ads are only accessable to *YOU*

## Requirements

- **Android 9.0 (API 28)** or higher
- **Spotify App**: Official Spotify app installed
- **Shizuku App**: Required for relaunching from background ([Download](https://github.com/RikkaApps/Shizuku/releases))

## Quick Start

### For Users

**Quick summary**:
1. Install [Shizuku](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) and start the service
2. Install [Spotify Ad Skipper](https://github.com/blu3bird/spotify-ad-skipper/releases)
- This app uses sensitive permissions (NOTIFICATION_LISTENER), you may have to temporarily display [Play Protect](https://developers.google.com/android/play-protect/warning-dev-guidance?hl=en#app-blocked) to install it
- If you are concerned about security refer to the *For Developers* section and compile the APK yourself after your favorite AI has reviewed the source code...but hey, if you can't trust a random GitHub developer, who can you trust?
3. Grant three permissions (Notification, Shizuku, Battery)
4. Configure the keyword to identify an ad (Hint: Try "Advertisement" in the language Spotify uses)
5. Done! Ads will be skipped automatically

Note: If your phone is not rooted you will have to restart Shizuku every time you reboot your phone.

### For Developers

**Quick summary**:
1. Install the required tools
- [JDK 21](https://www.oracle.com/java/technologies/javase/jdk21-archive-downloads.html) (v21 is required for Android Gradle Plugin 8.x)
- [Android SDK](https://developer.android.com/tools) and the following plugins:
  - build-tools;35.0.0
  - platforms;android-35
  - platform-tools
2. Connect to your phone/tablet
```bash
# either via USB or wireless
# use adb pair/connect for wireless
adb devices
```
2. Compile and install the app
```bash
./gradlew installDebug
```
3. Grant the app the required permissions
4. Watch the logs while Spotify is running to check if everything is working
```bash
adb logcat -v threadtime -s ShizukuController SpotifyController SpotifyAdListener
```

## License

This project is provided as-is for educational purposes. Use at your own risk.

## Disclaimer

This application is not affiliated with, endorsed by, or connected to Spotify AB or Shizuku. All trademarks are the property of their respective owners. The developers assume no liability for any consequences of using this software.

## Acknowledgments

- **Shizuku** by RikkaApps - Provides the privileged API access
- **Spotify** - For the music streaming service
- **Android Open Source Project** - For the platform and documentation
- **sihooney** - For creating the original spotify-ad-skipper this fork is based on
- **arpan-khan** - For various improvements on the original spotify-ad-skipper
