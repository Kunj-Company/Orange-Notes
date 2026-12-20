# Orange Notes — architecture & working agreement

Android clone of Apple Notes (iPhone, iOS 27 era, Liquid Glass look) with an orange accent.
Kotlin + Jetpack Compose, single `:app` module, package `company.kunj.orangenotes`, minSdk 26, compileSdk 37.2.
Local-first (no backend yet); ids are UUID strings and rows carry `revision`/tombstones so sync can be added later.

Research (read the parts relevant to your feature before coding):
- `/home/claude/research/apple-notes-features.md` — what Apple Notes does, screen by screen, with exact labels. This is the spec.
- `/home/claude/research/android-stack.md` — library notes/API snippets (may not exist yet; versions in `gradle/libs.versions.toml` are already verified to resolve and build).

## Layout
```
core/model/Document.kt     NoteDocument = list of Block (TextBlock | TableBlock | AttachmentBlock | DividerBlock), Span, DocumentText.derive
core/data/Entities.kt      Room entities, NoteSummary, SmartFilter, enums
core/data/Database.kt      DAOs + OrangeDatabase (version 1 — do NOT change the schema without telling the lead)
core/data/NotesRepository  the ONLY data API for features (AppGraph.repo)
core/data/Settings.kt      AppSettings + SettingsStore (AppGraph.settings); add fields WITH defaults
core/ui/Theme.kt           OrangeTheme.colors (iOS semantic colours, orange accent), OrangeType
core/ui/Glass.kt           GlassSurface, GlassIconButton, GlassCapsule(+Item), GroupedCard, RowSeparator, SectionHeader
nav/Routes.kt, AppNav.kt   routes + Navigator (back/openList/openNote/openSettings/openAttachmentsBrowser/openDrawing)
features/folders           FoldersScreen(nav)
features/noteslist         NotesListScreen(filter, title, nav)
features/editor            EditorScreen(noteId, autoFocus, nav)
features/attachments       AttachmentsApi.kt contract: rememberAttachmentInserter, AttachmentBlockView, AttachmentThumbnail, AttachmentsBrowserScreen, DrawingScreen
features/security          NoteLock contract (authenticate / sessionUnlocked / lockNow / install)
features/export            NoteExport contract (toMarkdown / fromMarkdown / toPlainText / shareNote / exportMarkdownFile / exportPdf / print)
features/settings          SettingsScreen(nav)
```

## Rules for every contributor
1. **Own only your packages** (listed in your brief). Do not edit files outside them, except: you may ADD dependencies
   (`gradle/libs.versions.toml`, `app/build.gradle.kts`), manifest entries, and `res/` files your feature needs — keep such
   edits minimal, append-only, and list every one in your final report. Never reformat shared files.
2. **Contracts are frozen**: public signatures in `core/`, `nav/`, `AttachmentsApi.kt`, `NoteLock.kt`, `NoteExport.kt`, and the
   screen entry points must not change. Call other features only through those contracts (their bodies are stubs in your
   worktree; real implementations land at merge). If a contract is truly insufficient, add an overload in YOUR package or
   report it — do not change the signature.
3. If you need a small addition to `core/` (a repository method, a settings field with a default, a colour), you may add it
   — additive only, never modify existing behaviour — and report it.
4. **UI must look like Apple Notes on iOS 26/27**, not Material: grouped inset lists, large titles, floating glass buttons
   from `core/ui/Glass.kt`, bottom search capsule + round compose button, iOS-style sheets/menus, orange accent wherever
   Apple uses yellow. Use `OrangeTheme.colors` / `OrangeType`; no hard-coded Material colours. Support light + dark, edge-to-edge
   (handle system bar + IME insets yourself; the activity is edge-to-edge with adjustResize).
5. Icons: `androidx.compose.material.icons` (extended set is on the classpath); prefer `Icons.Outlined`/`Rounded` that resemble SF Symbols.
6. State: plain `ViewModel` + `StateFlow` or `remember`/`collectAsStateWithLifecycle`; get data via `AppGraph.repo`/`AppGraph.settings`. No DI framework.
7. Strings in English, hard-coded in Kotlin is fine.

## Building (IMPORTANT — the machine has 2 cores and a 6 GB memory cap shared by everyone)
- Always build with `/home/claude/bin/gw <tasks>` from the project root (it serialises builds across worktrees with a lock and sets ANDROID_HOME).
  NEVER run `./gradlew` or `gradle` directly, never pass `--no-daemon`, never start a second daemon, never change `gradle.properties`.
- Compile check: `/home/claude/bin/gw :app:compileDebugKotlin 2>&1 | grep -E "^e:|BUILD"`. Write a good chunk of code between compiles; builds queue behind other people's.
- Tests: JVM/Robolectric under `app/src/test/java/...` (see `core/RepositoryTest.kt` for the setup: `@Config(sdk=[35], application = android.app.Application::class)` + `AppGraph.init(ctx, inMemory = true)`).
  Run only your own: `/home/claude/bin/gw :app:testDebugUnitTest --tests "company.kunj.orangenotes.features.<yours>.*"`.
- There is no emulator. Put real logic (editor operations, parsers, exporters, filters) in pure Kotlin classes and unit-test it.
- Before finishing: `compileDebugKotlin` must show no errors in your files and your tests must pass.

## Shared working tree (IMPORTANT)
Several contributors edit this SAME directory at the same time, each in their own packages.
- Do NOT run any git command that changes state (no commit, add, stash, checkout, reset, restore, clean, worktree). The lead commits. `git status`/`git diff` are fine.
- A compile may fail because of someone else's half-written file. Look only at errors whose path is in YOUR files
  (`... | grep -E "^e:" | grep -E "features/<yours>"`). If the only errors are in other people's packages, do not touch their
  code: keep working, or `sleep 120` and retry (up to ~8 times) when you need a full green build to run your tests.
- Shared files (`AndroidManifest.xml`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `res/values/*.xml`) are edited live by
  others too: re-read immediately before each edit, make small append-only edits with the Edit tool, never rewrite the whole file.
- Never delete or move files you did not create.
