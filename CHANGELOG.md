# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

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

[Unreleased]: https://github.com/Kunj-Company/Orange-Notes/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/Kunj-Company/Orange-Notes/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/Kunj-Company/Orange-Notes/releases/tag/v0.1.0
