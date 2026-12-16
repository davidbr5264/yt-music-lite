# YTM Lite — Lightweight Personal YouTube Music Client for Android

A minimal, ad-free personal YouTube Music player built with **Kotlin**, **Jetpack Compose**, **NewPipeExtractor**, and **AndroidX Media3**, pre-configured to compile a signed release APK on **GitHub Actions**.

## Features
- **YouTube Music Song Search:** Queries YTM songs directly via `NewPipeExtractor` (`music_songs` filter) without requiring Google account login.
- **On-Demand Stream Resolution:** Uses Media3's `ResolvingDataSource` to fetch fresh `googlevideo.com` audio streams right before playback so queued tracks never expire with `403 Forbidden`.
- **Background Playback & Lock-Screen Controls:** Powered by Media3 `ExoPlayer` and `MediaSessionService` with headphone disconnect pause support.
- **Local Saved Library:** Save favorite tracks locally on-device.

## GitHub Actions Signed APK Setup

### 1. Generate a Release Keystore (One-Time)
```bash
keytool -genkeypair -v \
  -keystore release.jks \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -alias ytm_personal
```

### 2. Encode the Keystore to Base64
- **macOS / Linux:**
  ```bash
  base64 -i release.jks | tr -d '\n'
  ```
- **Windows (PowerShell):**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard
  ```

### 3. Add GitHub Repository Secrets
Go to **Settings → Secrets and variables → Actions → New repository secret** and add:
- `KEYSTORE_BASE64`: The single-line Base64 string from Step 2
- `KEYSTORE_PASSWORD`: Your keystore password
- `KEY_ALIAS`: `ytm_personal`
- `KEY_PASSWORD`: Your key password

### 4. Trigger Build
Push to `main` (or trigger **Build Release APK** manually in the **Actions** tab) and download the signed APK from the `ytm-lite-release` workflow artifact.
The app has no native code, so a single APK runs on every device (ARM, x86 emulators, ...); the former per-ABI split produced identical files.

## Keeping it working
YouTube changes its internals every few weeks. If search or playback suddenly fails, the first thing to do is bump `NewPipeExtractor` in `app/build.gradle.kts` to the latest tag (https://github.com/TeamNewPipe/NewPipeExtractor/releases) and rebuild.

## How playback works (important)
Streams from the current extractor come from YouTube's visionOS client. `PlaybackService` therefore fetches them the way the NewPipe app does: POST with a 2-byte body, the matching visionOS `User-Agent`, and an incrementing `rn` parameter. Resolved URLs are cached until just before their `expire=` time, and a 403/410 triggers one automatic URL refresh.
