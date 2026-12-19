# QA Report

**Date:** 2026-12-19  
**Scope:** Android app source, manifest, layouts, resources, and build workflow  
**Review method:** Seven independent static code reviews plus local resource checks

## Confirmed bugs found and fixed

1. **Overlapping manual and scheduled syncs could send duplicate backups.** Both entry points could read the same `last_synced` checkpoint before either send completed. `SyncRunner.run()` is now synchronized so only one sync can read, send, and advance the checkpoint at a time.
2. **Content could render beneath system bars on Android 15.** With target SDK 35, both the main screen and rationale screen now apply system-bar and display-cutout insets to their root views.
3. **The previous GitHub Actions build failed Kotlin compilation.** `MainActivity` assigned in both a `try` and a catch branch to a `val`; changed it to a mutable local. A successful follow-up build is still pending.

The other independent reviews did not report additional high-confidence bugs. This is not a guarantee that every possible defect has been found.

## Checks run

- **Passed:** All 8 Android XML files parsed successfully.
- **Passed:** All 35 string resources and Kotlin view-ID references resolved.
- **Passed:** `git diff --check`.
- **Failed, then fixed:** GitHub Actions reported `MainActivity.kt:151:21: 'val' cannot be reassigned` for commit `cf72eda`. The local variable was changed to `var`.
- **Passed:** GitHub Actions built the debug APK successfully from commit `7d6ad2c` (run 3).
- **Not run:** On-device end-to-end tests. This environment has no `adb`/emulator available.

## Remaining verification

Test on an Android 15 device or emulator. In particular, verify concurrent manual/periodic sync, system-bar spacing on both screens, hiding and restoring the launcher icon through the Quick Settings tile, and automatic movement of a sent backup email to Trash.
