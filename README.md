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
Push to `main` (or trigger **Build Signed Release APK** manually in the **Actions** tab) and download the architecture-specific signed APKs from the workflow artifacts:
- `ytm-personal-armeabi-v7a-release` (`app-armeabi-v7a-release.apk` for 32-bit ARMv7 devices)
- `ytm-personal-arm64-v8a-release` (`app-arm64-v8a-release.apk` for 64-bit ARMv8 devices)
