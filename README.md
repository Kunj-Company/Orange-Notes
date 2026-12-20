# Orange Notes

An Android take on Apple Notes (iPhone, iOS 26/27 Liquid Glass era) with an orange accent. Kotlin + Jetpack Compose, local-first.
Package `company.kunj.orangenotes`, minSdk 26, compileSdk 37.2.

## Build
```
./gradlew :app:assembleDebug        # APK in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest    # 220 JVM/Robolectric tests
```
Needs JDK 17+ and Android SDK platform 37.2. Toolchain: Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00.

## What is in it
- **Folders**: nested folders, Smart Folders (tags, dates, checklists, attachments, folders, quick notes, pinned, locked), tags, Recently Deleted (30 days), reorder/rename/move/delete.
- **Notes list**: list and gallery views, pinned section, iOS date groups, swipe actions, context menus, multi-select, per-folder sort, full-text search with suggested filters.
- **Editor** (custom block editor): Title/Heading/Subheading/Body/Monostyled, bold/italic/underline/strikethrough, five highlight colours, bulleted/dashed/numbered lists, checklists (optional auto-sort), block quotes, indent, collapsible sections, tables, divider lines, links and `>>` note links, #tags, math results, find & replace, undo/redo, Markdown paste, Lines & Grids.
- **Attachments**: photos/videos, camera, document scanner (ML Kit), audio recording with best-effort transcription, files, scan text, drawing canvas (androidx.ink: pen, marker, pencil, eraser, lasso, ruler), attachments browser, viewers.
- **Locking**: biometrics / device credential or a custom password; locked content encrypted with an Android Keystore AES-256-GCM key.
- **Export**: share, Markdown (zip with attachments), PDF, print, Copy as Markdown.
- **Backup & restore**: whole-app .zip (notes, folders, attachments, settings); import as Add or Replace All; locked notes travel encrypted with a backup password (PBKDF2 + AES-GCM).
- **Motion**: spring-based iOS push/pop with dim, edge shadow and a cascading back; predictive back; opening animation; high frame-rate hints for 120 Hz screens.
- **About**: links, credits and release notes (`features/about/AboutScreen.kt` — edit `AboutInfo` / `Changelog`).
- **System**: Glance widgets (Folder, Note, Quick Note) with live previews in the widget picker, launcher shortcuts, Quick Settings tile, share target, "Add to Orange Notes" text action, default-notes-app intent.

## Not built
Cloud sync, web access, sharing/collaboration, mentions and Apple Intelligence features. The schema is sync-ready (UUID ids, revisions, tombstones).
See `ARCHITECTURE.md` for structure and `docs/` for the research the build followed.

## Status
Compiles, and logic plus screens are covered by Robolectric tests; it has **not yet been run on a physical device**.
Camera, scanner, recorder, biometrics, widgets, blur and soft-keyboard behaviour need a device pass.
