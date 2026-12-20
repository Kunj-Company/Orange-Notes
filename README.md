<p align="center">
  <img src="docs/assets/icon.svg" width="112" alt="Orange Notes icon">
</p>

<h1 align="center">Orange Notes</h1>

<p align="center">
  Calm, private notes for Android — the simplicity of Apple Notes, rebuilt natively with Kotlin and Jetpack Compose.
</p>

<p align="center">
  <a href="https://github.com/Kunj-Company/Orange-Notes/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/Kunj-Company/Orange-Notes/actions/workflows/ci.yml/badge.svg"></a>
  <a href="https://github.com/Kunj-Company/Orange-Notes/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Kunj-Company/Orange-Notes?color=ff8d28"></a>
  <a href="LICENSE"><img alt="MIT license" src="https://img.shields.io/badge/license-MIT-ff8d28"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3ddc84">
</p>

<p align="center">
  <a href="https://kunj-company.github.io/Orange-Notes/"><b>Website</b></a> ·
  <a href="https://github.com/Kunj-Company/Orange-Notes/releases/latest"><b>Download</b></a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="https://kunj-company.github.io/Orange-Notes/privacy.html">Privacy</a>
</p>

<p align="center"><img src="docs/assets/screens.png" alt="Notes list, a rich note in light and dark mode, and the About page"></p>

## Features

- **Folders, Smart Folders and tags**: nested folders, `#tags`, and Smart Folders built from tags, dates, checklists, attachments, pinned or locked notes. Deleted notes stay in Recently Deleted for 30 days.
- **Notes list**: list or gallery view, pinned notes, iOS-style date groups, swipe actions, context menus, multi-select and full-text search with suggested filters.
- **Rich editor**: Title / Heading / Subheading / Body / Monostyled, bold, italic, underline, strikethrough, five highlight colours, bulleted, dashed and numbered lists, checklists that can sort themselves, block quotes, indents, collapsible sections, tables, divider lines, links, `>>` note links, math results, find and replace, undo and redo, Markdown paste, lines and grids.
- **Attachments**: photos and videos, camera, document scanner, audio recording with on-device transcription, any file, scan text, and a drawing canvas (pen, marker, pencil, eraser, lasso, ruler) built on `androidx.ink`.
- **Locked notes**: biometrics, device credential or a custom password; content encrypted with an Android Keystore AES-256-GCM key.
- **Backup and export**: whole-app backup to one `.zip` (Add or Replace on import; locked notes encrypted with a backup password), Markdown, PDF, print and Copy as Markdown.
- **Home screen**: Folder, Note, Quick Note, Today, Reminders, Pinned Notes and Capture widgets with live previews, launcher shortcuts, Quick Settings tile, share target and a "Add to Orange Notes" text action.
- **Memory tools**: a Reminders tab with natural-language entry and reminders found in your notes, version history with a "Show Changes" view, a timeline of everything by day, automatic backlinks (`[[Title]]`, mentions) and related notes.
- **Capture**: Daily Notes, Voice Notes with on-device transcription, searchable text in photos and scans, a web clipper, and a Quick Note from the lock screen.
- **Tablets**: an iPad-style split view with sidebar, list and note panes on tablets and unfolded foldables.
- **Themes**: Orange, Classic, Sakura, Matcha, Ocean, Lavender, Graphite, Paper, Kunj, Midnight and Wallpaper, in light and dark; widgets follow along.
- **Motion**: spring-based navigation tuned for 120 Hz screens, a cascading back gesture with predictive back, and Liquid Glass-style controls in light and dark.

<p align="center"><img src="docs/assets/widgets.png" alt="Folder, note and quick note widgets"></p>

## Privacy

Orange Notes has no accounts, analytics, ads or cloud services. Notes and attachments stay in the app's private storage. Transcription, text recognition, reminder detection, backlinks and related notes all run on the device; nothing is sent to AI services. The only network request the app makes is fetching a page you share to the web clipper. See the [privacy policy](https://kunj-company.github.io/Orange-Notes/privacy.html).

## Install

Download the APK from [Releases](https://github.com/Kunj-Company/Orange-Notes/releases/latest) and open it on your phone (allow installs from your browser or file manager when Android asks). Android 8.0 (API 26) or later.

## Build from source

Requirements: JDK 17 or newer and the Android SDK with platform **android-37.2** (`sdkmanager "platforms;android-37.2"`).

```bash
git clone https://github.com/Kunj-Company/Orange-Notes.git
cd Orange-Notes
./gradlew :app:assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # JVM + Robolectric tests
```

Toolchain: Gradle 9.9 (wrapper), Android Gradle Plugin 9.5, Kotlin 2.5, Compose BOM 2026.12, Room 2.8.

## Project structure

```
app/src/main/java/company/kunj/orangenotes/
  core/        data model, Room database, repository, theme and glass UI kit
  nav/         routes and navigation (iOS-style transitions)
  features/    folders, noteslist, editor, attachments, export, security,
               backup, widget, integration, settings, about, tablet,
               reminders, versions, timeline, connections, capture, home
```

Read [ARCHITECTURE.md](ARCHITECTURE.md) before making larger changes. Research notes that guided the design live in [docs/research](docs/research).

## Contributing

Bug reports, ideas and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md). Security issues: see [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE) © 2026 Abhiram · [Kunj.company](https://github.com/Kunj-Company)

Orange Notes is an independent project and is not affiliated with or endorsed by Apple Inc. "Apple Notes" is a trademark of Apple Inc.
