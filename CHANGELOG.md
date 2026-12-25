# Changelog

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
