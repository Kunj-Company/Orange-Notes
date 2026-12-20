# Architecture

Orange Notes is a single-module Android app (`:app`, package `company.kunj.orangenotes`) written in Kotlin with
Jetpack Compose. It is local-first: there is no server. Ids are UUID strings and rows carry `revision` counters and
tombstones so that sync can be added later without a data migration.

## Layout

```
core/model/Document.kt      NoteDocument = list of Block (TextBlock | TableBlock | AttachmentBlock | DividerBlock),
                            inline Span formatting, DocumentText.derive (title, snippet, tags, counts)
core/data/Entities.kt       Room entities (notes, folders, attachments), NoteSummary, SmartFilter
core/data/Database.kt       DAOs and OrangeDatabase (schemas exported to app/schemas)
core/data/MemoryEntities.kt reminders, note_versions and note_links tables with their DAOs
core/data/NotesRepository   the data API every feature uses (AppGraph.repo); NoteChangeListener hooks
                            (beforeSave / afterSave / beforeDeletePermanently) let features follow edits
core/data/Settings.kt       AppSettings + SettingsStore (DataStore, one JSON blob; add fields with defaults)
core/AppGraph.kt            manual dependency container, initialised in OrangeNotesApp
core/ui/                    OrangeTheme colours and type, Liquid Glass kit (GlassSurface, GlassMenu, GlassSheet),
                            navigation motion (NavTransitions.kt)
nav/                        type-safe routes, Navigator, AppNav (NavHost)
features/folders            Folders screen, Smart Folder editor, tags
features/noteslist          notes list, search, shared iOS-style UI kit in noteslist/ui
features/editor             block editor: pure-Kotlin DocumentEditor + Compose UI
features/attachments        pickers, camera, scanner, recorder, viewers, drawing (androidx.ink)
features/export             Markdown, plain text, PDF, print, share
features/security           NoteLock (biometrics / password), Keystore crypto
features/backup             whole-app backup and restore
features/widget             Glance widgets and live previews
features/integration        shortcuts, Quick Settings tile, share target
features/settings, about    settings and About page
features/home               Today / Reminders / Timeline tiles on the Folders screen
features/tablet             iPad-style split view for tablets and unfolded foldables
features/reminders          Reminders tab, natural-language date parser, alarms and notifications
features/versions           note version history (snapshots, pruning, word-level diff, restore)
features/timeline           everything over time, by day
features/connections        backlinks, mentions ([[Title]]) and related notes (TF-IDF)
features/capture            daily notes, voice notes, OCR indexing, web clipper, lock-screen quick note
```

## Principles

- **Screens talk to data only through `AppGraph.repo` / `AppGraph.settings`.** State lives in a `ViewModel` or in
  `remember` with `StateFlow`s; there is no DI framework.
- **Logic that can be pure Kotlin is pure Kotlin** (editor operations, parsers, exporters, filters, backup codec) and is
  covered by JVM tests. Compose screens are covered by Robolectric tests, some of which save screenshots.
- **The UI follows iOS 26 Notes, not Material**: inset grouped lists, large titles, floating glass controls from
  `core/ui`, orange where Apple uses yellow, light and dark themes, edge-to-edge with correct insets.
- **Privacy is a product requirement.** No note content, attachment or derived text leaves the device: no analytics,
  no remote APIs, no cloud AI. Smart features (OCR, transcription, parsing) run on-device.
- **Schema changes** need a new Room version with an `AutoMigration` or `Migration`, and the exported schema JSON in
  `app/schemas` must be committed.

## Testing

```
./gradlew :app:testDebugUnitTest                                   # everything
./gradlew :app:testDebugUnitTest --tests "company.kunj.orangenotes.features.editor.*"
```

Robolectric tests use `@Config(sdk = [35], application = android.app.Application::class)` and
`AppGraph.init(context, inMemory = true)`; see `core/RepositoryTest.kt`. Screenshot tests write PNGs to
`$TMPDIR/orange-shots/`.
