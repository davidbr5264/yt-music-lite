# Changelog

## 1.12.1

- Fixed the release build: `setSearchKind` clashed with the generated property setter.
- Artist pages show the first songs at once while looking for more.
- Stream lookup locks are released after use.
- CI runs tests and the release build in one Gradle call, cancels superseded runs and uses
  Node 24 actions.

## 1.12.0

### Audio quality
- Decoding now produces 32-bit float audio where the device supports it (it was 16-bit before),
  and a decoder that fails to start falls back to the next one.
- Stream choice is unchanged in principle (highest bitrate: Opus ~160 kbps, else AAC 128 kbps),
  but at equal bitrate Opus is now preferred over AAC.
- The Now Playing screen shows the stream in use, for example "Opus \u2022 160 kbps".

### Tests
- New tests for the stream label.

## 1.11.0

### Album pages
- Search has Songs and Albums chips. Opening an album shows its songs in order, with Play,
  Shuffle and Save as playlist; tapping the album's artist opens the artist page.
- Artist pages have Songs and Albums tabs. Albums are only fetched when that tab is opened.

### Performance
- Queue changes are written to storage once per burst (autoplay, shuffle, several adds) instead
  of on every change; a pending write is flushed when the service stops.
- Row menus are built only while a menu is open, instead of for every row on screen.
- Album search pages and album song lists are remembered for 10 minutes.

### Tests
- New tests for album filtering and artist-name cleanup.

## 1.10.0

### Artist pages
- Tap an artist name (song rows, Queue, Now Playing) to browse their songs, with Play and
  Shuffle. Songs come from a song search for the name, keeping those credited to the artist.

### Search history and suggestions
- Tapping the search box shows recent searches (removable, with Clear); typing shows
  suggestions after a short pause, with your own matching searches first.

### Performance
- The first page of a search is kept for 10 minutes, so reopening an artist or repeating a
  search costs no data; suggestions and the song lookups used by "Skip music videos" are
  remembered too (small LRU caches).

### Tests
- New tests for the artist filter, search history and the LRU map.

## 1.9.0

### Library moved to Room
- Saved songs now live in a Room database (`ytm_lite.db`) instead of one JSON string in
  SharedPreferences. Toggling a heart is a single-row write and the lists update from the
  database as a Flow.
- **Automatic migration:** on first start the old `ytm_lite_library` / `saved_tracks` JSON is
  copied into Room (order kept). The old JSON is left in place as a safety copy.

### Playlists
- Create, rename, delete, reorder and remove songs; play or shuffle a playlist.
- "Add to playlist" in every song menu and on the Now Playing screen; "Save queue as playlist".
- Export/Import now include playlists (file version 2; version 1 files still import).

### Now Playing screen
- Tap the mini player: large artwork, seek bar, previous/play/next, shuffle, repeat,
  save, add to playlist, sleep timer, up next, jump to queue.

### Code structure
- `MainActivity` is now ~20 lines. Screens live in `ui/screens`, shared pieces in
  `ui/components`, theme in `ui/theme`; `LibraryViewModel` owns saved songs, playlists and backup.

### Performance
- Offline sync no longer walks the whole download cache once per saved song (was O(N^2)).
- `playable()` no longer scans the download cache for every queue change.
- Starting a song checks one cache key instead of listing the cache.
- Album art uses the shared OkHttp pool with a bounded memory cache and a 48 MB disk cache.
- Progress polling slows down while paused; the sleep-timer listener ignores unrelated settings.
- Lazy lists declare content types; `TrackItem` moved out of the extractor file.

### Tests
- New tests for playlist rules, backup JSON (v1/v2/bare array) and song matching.
