# YTM Lite — Lightweight Personal YouTube Music Client for Android

A minimal, ad-free personal YouTube Music player built with **Kotlin**, **Jetpack Compose**, **NewPipeExtractor**, and **AndroidX Media3**, pre-configured to compile a signed release APK on **GitHub Actions**.

## Features
- **YouTube Music Song Search:** Queries YTM songs directly via `NewPipeExtractor` (`music_songs` filter) without requiring Google account login.
- **On-Demand Stream Resolution:** Uses Media3's `ResolvingDataSource` to fetch fresh `googlevideo.com` audio streams right before playback so queued tracks never expire with `403 Forbidden`.
- **Background Playback & Lock-Screen Controls:** Powered by Media3 `ExoPlayer` and `MediaSessionService` with headphone disconnect pause support.
- **Local Saved Library:** Save favorite tracks locally on-device, with JSON export and import.
- **Seek bar, previous/next**, and the queue and position are restored after a restart.
- **Audio quality:** Best, Normal or Data saver.
- **Similar-song queue:** tapping a search result queues related songs, leaving out other titles that match.
- **Queue screen** with Play next, Add to queue, reorder, remove, shuffle and repeat.
- **Offline saved songs** (optional). Downloads run while the app is alive and resume later.
- **Skip music videos** (optional): related songs and autoplay add song versions only.
- **Autoplay** of related songs (optional), a **sleep timer**, and headset "play" resumption.
- **Dependabot** proposes new NewPipeExtractor releases.
- **Disk cache:** up to 512 MB of audio, least recently played removed first.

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
`YoutubeDataSource` resolves a watch URL, then reads the audio in 512 KB ranges. It first uses the NewPipe app's request form (POST with a `range=` parameter, visionOS `User-Agent`, incrementing `rn`). On HTTP 403/410 it tries a plain ranged GET, then a freshly resolved URL.

If a song fails, the app shows the reason; `adb logcat -s PlaybackService` has the full stack trace. `SignInConfirmNotBotException` or a reCaptcha message means YouTube is blocking your network, which a rebuild will not fix.
