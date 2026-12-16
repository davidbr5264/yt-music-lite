# YTM Lite v4 — Code Review

> **Not compiled.** The review sandbox has no Android SDK / Google Maven access, so none of
> this has been built or run. The first CI run is the real test; see "Verify first" at the end.

## What the app is
Compose UI -> `MediaController` -> `PlaybackService` (Media3 `MediaSessionService` + ExoPlayer).
Search and stream extraction use NewPipeExtractor through an OkHttp `Downloader`. Tracks are
queued with their *watch-page* URL, and a `ResolvingDataSource` swaps in a fresh googlevideo URL
at open time. Saved tracks live in SharedPreferences as JSON. Small, clean, sensible design.

## Bugs found (and fixed in this version)

| # | Severity | Issue | Fix |
|---|----------|-------|-----|
| 1 | **High** | NewPipeExtractor **v0.24.4** is ~2 years old. YouTube has since enforced SABR (worked around in extractor v0.26.3) and changed clients repeatedly; old versions typically return no streams / 403s. | Bumped to **v0.27.1** (latest, Nov 2026). |
| 2 | **High** | Resolver ran a full extraction (several HTTP calls + JS work) on **every** `open()`, including every seek and retry. | In-memory LRU cache keyed by track, expiry parsed from the URL's `expire=` param, per-track lock so concurrent opens don't duplicate work. |
| 3 | **High** | Resolver threw `IllegalStateException` / NewPipe `ExtractionException` (not `IOException`). ExoPlayer treats those as fatal, skipping its retry logic. | Everything is wrapped as `IOException` (`StreamResolveException`). |
| 4 | **High** | No `onPlayerError` handling: one dead track (removed, geo-blocked, expired URL) stopped the whole queue. | On 403/410: invalidate + retry once in place. Otherwise skip to next, max 3 in a row (so being offline doesn't burn the queue). |
| 5 | **High** | R8 rules incomplete (`javax.script`, `jdk.dynalink`, `java.beans`, protobuf fields, prettytime resources, jspecify). Likely "Missing class" release-build failure or runtime crashes. | Rules aligned with NewPipe's official rules. |
| 6 | Med | Rotation wiped search results, query and tab, and recreated the MediaController. | `MainViewModel` + `rememberSaveable`. |
| 7 | Med | Overlapping searches could finish out of order and overwrite newer results; `runCatching` also swallowed `CancellationException`. | Previous job cancelled; cancellation rethrown. |
| 8 | Med | Play/Pause used `isPlaying`, which is false while buffering — so during the multi-second resolve the button said "Play" and tapping did nothing. After an error the player sat in IDLE and "Play" did nothing. | Uses `playWhenReady` + state; spinner while buffering; IDLE -> `prepare()`; ENDED -> restart. |
| 9 | Med | `LazyColumn(key = url)` crashes with duplicate URLs in results. | `distinctBy { url }`. |
| 10 | Med | Corrupt saved-library JSON threw on startup (crash loop); prefs read on main thread; list re-parsed on every toggle. | Defensive parse, in-memory cache, loaded off-main. |
| 11 | Med | No `WAKE_LOCK` / `setWakeMode`: streaming can stall with screen off. | Added. |
| 12 | Low | `onTaskRemoved` not handled: paused service lingered after swipe-away. | Stops service if not playing. |
| 13 | Low | `savedTracks.map{}.toSet()` rebuilt on every recomposition. | Computed once in the ViewModel. |
| 14 | Low | URL check used `contains("youtube.com/watch")` on the whole string. | Proper host/path check. |
| 15 | Low | CI: unsigned build (missing secrets) gives a confusing failure; secrets interpolated into shell; no timeout/concurrency/permissions. | Explicit check, env vars, least-privilege permissions, concurrency, timeout, R8 mapping artifact. |

## Optimizations made
- Resolved-URL cache + **prefetch of the next track's URL** on each transition (near-gapless).
- Coil shares the app's OkHttpClient; memory cache 10% of heap, disk cache 32 MB (default is up to 250 MB and a second HTTP client).
- Thumbnails: picks the smallest image >= 200px instead of always the largest.
- Dropped `material-icons-extended` (big dependency, slow dex/CI) for two tiny vector drawables.
- `StateFlow` + `collectAsStateWithLifecycle` (no work while backgrounded).
- Gradle: parallel, build cache, configuration cache, 3 GB heap; JitPack restricted to the NewPipe group.
- `versionCode` follows `GITHUB_RUN_NUMBER` so each CI build installs as an update.
- Edge-to-edge configured explicitly (targetSdk 35 enforces it).

## Recommendations not applied (your call)
1. **Biggest risk: YouTube drift.** This design depends on an unofficial API. Expect to bump
   NewPipeExtractor every few weeks; consider a scheduled Dependabot/Renovate PR for it.
2. **Playback hardening.** NewPipe's own app uses a custom YouTube data source (UA matching the
   client, `range=` query param chunking). Plain `OkHttpDataSource` can hit throttling/403 on some
   client URLs. The 403 retry helps, but if you see it often, copy that approach.
3. Add a Media3 `SimpleCache` *outside* the resolving factory (key = watch URL): repeat plays and
   seeks hit disk and skip extraction entirely.
4. Product gaps: seek bar, previous/repeat/shuffle, search pagination (only page 1 today),
   persisted queue, playlists, Room/DataStore instead of JSON in prefs once the library grows.
5. Check in a **Gradle wrapper** (`gradle wrapper --gradle-version 8.9`) so local builds match CI.
6. ABI splits: only a tiny AndroidX native lib differs per ABI, so one universal APK is simpler.
   Splits also break running debug builds on x86 emulators.
7. Narrow the `-keep class org.schabi.newpipe.extractor.**` rule to shrink the APK; test release
   builds thoroughly if you do.
8. `allowBackup="true"` backs up the saved library (good) — add `dataExtractionRules` if you want
   control over what is included.
9. Unofficial YouTube access is against YouTube's ToS and can stop working; fine for personal
   use, but don't distribute it.

## Verify first
- `gradle assembleRelease` passes R8 (rules are from memory of NewPipe's official set; add any
  `missing_rules.txt` suggestions R8 prints).
- Search -> play -> seek -> skip -> screen off for a few minutes -> rotate.
- Coil 3.0.4 API usage in `YtmApplication` (`OkHttpNetworkFetcherFactory`, `DiskCache.directory`).

## Follow-up: "no playback" / YouTube bot check
The app now shows the real failure in a red banner above the mini player (and logs it under tags
`YtmRepository` / `PlaybackService`), instead of failing silently. Mitigations added:
- **IPv4-preferred DNS** (extraction and streaming stay on the same address; mobile IPv6 ranges are
  flagged first, and googlevideo URLs are signed for the resolving IP).
- **Always send `Range: bytes=0-`** to googlevideo (plain GETs can 403 where ranged ones get 206).
- **Bot check no longer skips the whole queue**; playback stops and the banner explains why.

If the banner says "not a bot": that is a block on your network/IP, not a code bug. Switch
Wi-Fi <-> mobile data or wait. Lasting fixes need a PO-token provider (BotGuard in a WebView, as
the NewPipe app does) or a signed-in session; neither is implemented here.
