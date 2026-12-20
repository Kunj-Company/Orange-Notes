# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

## [0.3.2] - 2026-12-21

### Added
- **Themes**: ten colour themes — Orange, Classic, Sakura, Matcha, Ocean, Lavender, Graphite, Paper, Kunj and Midnight — plus Wallpaper (your Android 12+ wallpaper colours). Paper, Kunj and Midnight also change page and background tones. Pick one in Settings › Themes, with live previews; switching fades smoothly.
- Widgets follow the chosen theme.

### Changed
- Settings › Appearance now holds Themes and the Automatic / Light / Dark choice; the orange highlight stays orange in every theme.
- Release APKs are signed with the project's release key, and CI no longer produces debug builds.

## [0.3.1] - 2026-12-21

### Fixed
- Going back no longer shrinks the page into a card that fades away. Back and forward navigation now match iOS: the page slides off to the right while the one beneath slides back in out of a light dim, following your finger with the back gesture.
- Glass buttons no longer blur and ghost the other page during a transition; each screen has its own glass backdrop, and the dim never redraws the page.

## [0.3.0] - 2026-12-21

### Added
- **Tablet view**: iPad-style split view on tablets and unfolded foldables — sidebar, notes list and note side by side, a full-screen editor toggle, keyboard shortcuts.
- **Reminders**: a Reminders tab (Today, Scheduled, All, Flagged, Completed) with natural-language entry ("call mom tomorrow at 5"), reminders suggested from dates found in your notes, notifications with Complete and Snooze, repeats, and checklist items that tick themselves when their reminder is done.
- **Version history**: automatic restore points while you edit, a word-level "Show Changes" view, restore and copy. Versions of locked notes are encrypted.
- **Timeline**: everything you did, by day — notes created and edited, reminders, photos, daily notes — with a month calendar.
- **Backlinks and related notes**: `[[Title]]` links that create the note if needed, "Linked From" and "Mentioned In" lists at the end of a note (one tap turns a mention into a link), and related notes by shared words, tags and links.
- **Capture**: Daily Notes, Voice Notes with on-device transcription, text recognition in photos and scans (searchable), a web clipper for shared links, and a Quick Note you can write from the lock screen.
- **Widgets**: Today, Reminders (complete from the home screen), Pinned Notes and Capture.
- Today, Reminders and Timeline tiles on the Folders screen; reminders are included in backups.

### Privacy
- All of the above runs on the phone. No note content is sent to any server or AI service; the web clipper fetches only the page you share.

## [0.2.0] - 2026-12-20

### Added
- Whole-app backup and restore: one `.zip` with notes, folders, attachments and settings; import as *Add to My Notes* or *Replace All*; locked notes are encrypted with a backup password.
- About page with credits, links and release notes.
- Live widget previews in the widget picker (generated previews on Android 15+, static previews on Android 12–14).
- Opening animation out of the splash screen.

### Changed
- Screen transitions now use critically damped springs with a drawn dim and edge shadow, smooth on 120 Hz displays; back "cascades" (the page shrinks into a card) and follows the predictive back gesture.
- Redesigned Folder, Note and Quick Note widgets: thumbnails, checklist circles, an orange compose button, better empty states and fixed rows sized to the widget.

## [0.1.0] - 2026-12-20

### Added
- First release: folders, Smart Folders, tags, Recently Deleted; list and gallery views, pinning, swipe actions, search; rich editor with styles, highlights, lists, checklists, tables, links, note links and math results; attachments (photos, video, camera, scanner, audio, files, drawing); locked notes; share, Markdown, PDF and print export; widgets, shortcuts, Quick Settings tile and share target.

[Unreleased]: https://github.com/Kunj-Company/Orange-Notes/compare/v0.3.2...HEAD
[0.3.2]: https://github.com/Kunj-Company/Orange-Notes/compare/v0.3.1...v0.3.2
[0.3.1]: https://github.com/Kunj-Company/Orange-Notes/compare/v0.3.0...v0.3.1
[0.3.0]: https://github.com/Kunj-Company/Orange-Notes/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/Kunj-Company/Orange-Notes/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/Kunj-Company/Orange-Notes/releases/tag/v0.1.0
