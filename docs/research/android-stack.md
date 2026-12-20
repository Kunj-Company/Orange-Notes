# Orange Notes — Android tech stack (verified 20 Dec 2026)

Every version below was (a) confirmed present in `maven-metadata.xml` on Google Maven / Maven Central and (b) **resolved, compiled and unit-tested together** in a throwaway project (`/tmp/smoke`, key files copied to `/home/claude/research/smoke-verified/`):
`./gradlew :app:assembleDebug` → BUILD SUCCESSFUL (35 MB debug APK); `./gradlew :app:testDebugUnitTest` → 2/2 tests pass (Room in-memory FTS4 + Compose UI test + Roborazzi under Robolectric). No compatibility warnings in the logs.

## 0. `gradle/libs.versions.toml` (ready to paste)

```toml
[versions]
agp = "9.5.3"
kotlin = "2.4.21"            # NOT 2.5.0 — Hilt 2.61 cannot read Kotlin 2.5 metadata (see note)
ksp = "2.3.16"               # KSP 2.3+ is decoupled from the Kotlin version
composeBom = "2026.12.00"    # ui/foundation/animation/runtime 1.13.1, material3 1.5.0, icons 1.7.8
coreKtx = "1.20.0"
activity = "1.13.1"
lifecycle = "2.11.1"
navigation3 = "1.2.2"
room = "2.8.5"
datastore = "1.3.0"
hilt = "2.61"
androidxHilt = "1.4.0"
coroutines = "1.11.0"
serialization = "1.13.0"
ink = "1.0.0"
mlkitDocScanner = "16.0.0"
media3 = "1.11.1"
biometric = "1.4.0"
haze = "2.3.0"
backdrop = "2.0.2"           # optional alternative to haze-glass
glance = "1.2.0"
coil = "3.7.0"
work = "2.12.0"
junit = "4.13.2"
robolectric = "4.18.1"
roborazzi = "1.82.0"
androidxTestCore = "1.7.0"
androidxTestExtJunit = "1.3.0"
truth = "1.4.5"
turbine = "1.2.1"

[libraries]
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activity" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-navigation3 = { module = "androidx.lifecycle:lifecycle-viewmodel-navigation3", version.ref = "lifecycle" }
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
compose-ui = { module = "androidx.compose.ui:ui" }
compose-ui-graphics = { module = "androidx.compose.ui:ui-graphics" }
compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
compose-foundation = { module = "androidx.compose.foundation:foundation" }
compose-animation = { module = "androidx.compose.animation:animation" }
compose-material3 = { module = "androidx.compose.material3:material3" }
compose-material-icons-extended = { module = "androidx.compose.material:material-icons-extended" }
compose-ui-test-junit4 = { module = "androidx.compose.ui:ui-test-junit4" }
compose-ui-test-manifest = { module = "androidx.compose.ui:ui-test-manifest" }
navigation3-runtime = { module = "androidx.navigation3:navigation3-runtime", version.ref = "navigation3" }
navigation3-ui = { module = "androidx.navigation3:navigation3-ui", version.ref = "navigation3" }
room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
room-ktx = { module = "androidx.room:room-ktx", version.ref = "room" }
room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }
room-testing = { module = "androidx.room:room-testing", version.ref = "room" }
datastore-preferences = { module = "androidx.datastore:datastore-preferences", version.ref = "datastore" }
hilt-android = { module = "com.google.dagger:hilt-android", version.ref = "hilt" }
hilt-compiler = { module = "com.google.dagger:hilt-compiler", version.ref = "hilt" }
hilt-android-testing = { module = "com.google.dagger:hilt-android-testing", version.ref = "hilt" }
androidx-hilt-lifecycle-viewmodel-compose = { module = "androidx.hilt:hilt-lifecycle-viewmodel-compose", version.ref = "androidxHilt" }
androidx-hilt-work = { module = "androidx.hilt:hilt-work", version.ref = "androidxHilt" }
androidx-hilt-compiler = { module = "androidx.hilt:hilt-compiler", version.ref = "androidxHilt" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
ink-authoring = { module = "androidx.ink:ink-authoring", version.ref = "ink" }
ink-authoring-compose = { module = "androidx.ink:ink-authoring-compose", version.ref = "ink" }
ink-brush = { module = "androidx.ink:ink-brush", version.ref = "ink" }
ink-geometry = { module = "androidx.ink:ink-geometry", version.ref = "ink" }
ink-rendering = { module = "androidx.ink:ink-rendering", version.ref = "ink" }
ink-strokes = { module = "androidx.ink:ink-strokes", version.ref = "ink" }
ink-storage = { module = "androidx.ink:ink-storage", version.ref = "ink" }
mlkit-document-scanner = { module = "com.google.android.gms:play-services-mlkit-document-scanner", version.ref = "mlkitDocScanner" }
media3-exoplayer = { module = "androidx.media3:media3-exoplayer", version.ref = "media3" }
biometric = { module = "androidx.biometric:biometric", version.ref = "biometric" }
biometric-compose = { module = "androidx.biometric:biometric-compose", version.ref = "biometric" }
haze = { module = "dev.chrisbanes.haze:haze", version.ref = "haze" }
haze-blur = { module = "dev.chrisbanes.haze:haze-blur", version.ref = "haze" }
haze-blur-materials = { module = "dev.chrisbanes.haze:haze-blur-materials", version.ref = "haze" }
haze-glass = { module = "dev.chrisbanes.haze:haze-glass", version.ref = "haze" }
kyant-backdrop = { module = "io.github.kyant0:backdrop", version.ref = "backdrop" }
glance-appwidget = { module = "androidx.glance:glance-appwidget", version.ref = "glance" }
glance-material3 = { module = "androidx.glance:glance-material3", version.ref = "glance" }
coil-compose = { module = "io.coil-kt.coil3:coil-compose", version.ref = "coil" }
work-runtime-ktx = { module = "androidx.work:work-runtime-ktx", version.ref = "work" }
junit = { module = "junit:junit", version.ref = "junit" }
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }
roborazzi = { module = "io.github.takahirom.roborazzi:roborazzi", version.ref = "roborazzi" }
roborazzi-compose = { module = "io.github.takahirom.roborazzi:roborazzi-compose", version.ref = "roborazzi" }
roborazzi-junit-rule = { module = "io.github.takahirom.roborazzi:roborazzi-junit-rule", version.ref = "roborazzi" }
androidx-test-core = { module = "androidx.test:core-ktx", version.ref = "androidxTestCore" }
androidx-test-ext-junit = { module = "androidx.test.ext:junit-ktx", version.ref = "androidxTestExtJunit" }
truth = { module = "com.google.truth:truth", version.ref = "truth" }
turbine = { module = "app.cash.turbine:turbine", version.ref = "turbine" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
room = { id = "androidx.room", version.ref = "room" }
roborazzi = { id = "io.github.takahirom.roborazzi", version.ref = "roborazzi" }
```

There is deliberately **no `kotlin-android` plugin**: AGP 9 has built-in Kotlin. Declaring `kotlin-compose` at 2.4.21 in the root `plugins {}` block is what pins the Kotlin compiler to 2.4.21 (AGP 9.5 alone would default to 2.2.10).

### Compatibility note (read this first)

| Piece | Value | Why |
|---|---|---|
| Gradle wrapper | **9.8.2** | AGP 9.5 needs Gradle ≥ 9.6.0. The installed `/opt/gradle` is **8.14.3 — too old to build**, use it only to generate the wrapper. Kotlin 2.5 docs list 9.8.1 as the newest "fully supported" Gradle, so 9.8.x is the safe line (9.9.4 is current but untested here). |
| AGP | **9.5.3** | Latest stable (9.6.0 is rc01). Min JDK 17 (JDK 21 fine), default build-tools 36.0.0 (installed), max API 37. |
| Kotlin / Compose compiler plugin | **2.4.21** | 2.5.0 was released 2 Dec 2026 and **breaks Hilt 2.61**: `[Hilt] Provided Metadata instance has version 2.5.0, while maximum supported version is 2.4.0` (reproduced). Move to 2.5.x only after a Hilt release supports it. |
| KSP | **2.3.16** | Works with Kotlin 2.4.21 + AGP built-in Kotlin (verified). |
| compileSdk | **37.2** (`release(37) { minorApiLevel = 2 }`) | **API 36 is not enough.** Compose 1.12+ / core 1.19+ / haze 1.7.3+ / coil 3.6+ declare `minCompileSdk=37`, Compose 1.13.1 actually demands **37.1**, Kyant backdrop 2.0.2 demands **37.2**. `platforms;android-37.2` is now in `/opt/android-sdk/platforms` (37.0 and 37.1 too). Use 37.1 if you drop backdrop. |
| targetSdk | **36** | Meets Play's requirement, avoids Android 17 behaviour changes, and Robolectric 4.18.1 runs SDK 36 (verified). |
| minSdk | **26** | Every library here needs ≤ 24 except ML Kit GenAI speech (26). 26 also gives adaptive icons, `java.time`, autofill. Real blur needs 31, lens/refraction 33 (fallbacks below). |
| JVM target | 17 | `compileOptions` 17; built-in Kotlin follows `targetCompatibility` automatically. |

If you must stay on compileSdk 36 + Gradle 8.14.3 + AGP 8.13.2 instead, the newest libraries that still accept it are Compose 1.11.4, material3 1.4.0, core 1.18.0, navigation-compose 2.9.8, haze 1.7.2, coil 3.5.0 — i.e. no haze-glass. **Not recommended** and not build-tested.

### Build files (verified)

```kotlin
// settings.gradle.kts
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "OrangeNotes"; include(":app")

// build.gradle.kts (root)
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.roborazzi) apply false
}

// app/build.gradle.kts
plugins {
    alias(libs.plugins.android.application); alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization); alias(libs.plugins.ksp)
    alias(libs.plugins.hilt); alias(libs.plugins.room); alias(libs.plugins.roborazzi)
}
android {
    namespace = "company.kunj.orangenotes"      // pick your own
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26; targetSdk = 36; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }   // Robolectric
}
room { schemaDirectory("$projectDir/schemas") }
dependencies {
    implementation(platform(libs.compose.bom)); testImplementation(platform(libs.compose.bom))
    ksp(libs.room.compiler); ksp(libs.hilt.compiler); ksp(libs.androidx.hilt.compiler)
    // … implementation(libs.xxx) for the rest; debugImplementation(libs.compose.ui.tooling, libs.compose.ui.test.manifest)
}
```

```properties
# gradle.properties — this sandbox has ~8 GB shared with other agents; default settings got OOM-killed twice
org.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8
android.useAndroidX=true
org.gradle.workers.max=1
org.gradle.parallel=false
kotlin.compiler.execution.strategy=in-process
```
`local.properties`: `sdk.dir=/opt/android-sdk` (or `export ANDROID_HOME=/opt/android-sdk`).
Wrapper: in an **empty** dir with an empty `settings.gradle`, run `/opt/gradle/bin/gradle wrapper --gradle-version 9.8.2`, then copy `gradlew`, `gradlew.bat`, `gradle/wrapper/` in (running it inside the AGP 9 project fails because Gradle 8.14 can't load AGP 9). A ready wrapper is in `/home/claude/research/smoke-verified/`.
Cold build ≈ 4 min here; run with `--no-daemon` or stop daemons afterwards to free memory.

---

## 1. Core toolchain
See table above. Extra notes:
- `android.kotlinOptions {}` no longer exists; use top-level `kotlin { compilerOptions { … } }` if needed.
- kapt is gone under built-in Kotlin (only `com.android.legacy-kapt`); everything here is KSP.
- Material 3 is 1.5.0 via the BOM; use only `MaterialTheme`/`Text`/ripple as plumbing. `haze-blur-materials` reads `MaterialTheme.colorScheme.surface` as its default container colour, so keep a `MaterialTheme` wrapper or pass `containerColor` explicitly.
- `createComposeRule()` (v1) is deprecated in ui-test 1.13 → import `androidx.compose.ui.test.junit4.v2.createComposeRule` (StandardTestDispatcher semantics).

## 2. Persistence — Room 2.8.5 (KSP) + FTS4, DataStore 1.3.0
**Room 2.8.5, not Room 3.** Room 3 (`androidx.room3`, stable 3.0.3, Sept 2026) is real and adds `@Fts5`, but it is a new package, requires an explicit `SQLiteDriver`, and every DAO must be `suspend`/Flow — more surface for mistakes, less sample code. Room 2.8.5 on the framework SQLite is the low-risk choice; migrating later is mostly a package rename.

```kotlin
@Entity(tableName = "notes") data class NoteEntity(@PrimaryKey val id: String, val title: String, val plainText: String, val updatedAt: Long, val deletedAt: Long? = null)

@Fts4(contentEntity = NoteEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "notes_fts") data class NoteFts(val title: String, val plainText: String)

@Dao interface NoteDao {
    @Upsert suspend fun upsert(n: NoteEntity)
    @Query("SELECT notes.* FROM notes JOIN notes_fts ON notes.rowid = notes_fts.rowid WHERE notes_fts MATCH :q AND deletedAt IS NULL")
    suspend fun search(q: String): List<NoteEntity>
}
@Database(entities = [NoteEntity::class, NoteFts::class], version = 1) abstract class AppDb : RoomDatabase()
```
Verified in a Robolectric test: prefix query `ora*` matches, and `cafe*` matches "café" (unicode61 folds diacritics). Room generates the sync triggers for `contentEntity` FTS tables.
Pitfalls: keep a denormalised `plainText` column (block text joined by `\n`) for FTS and list previews; sanitise user input into FTS syntax (`"term"*` per token, escape quotes) or MATCH throws; String PKs are fine because FTS joins on the implicit `rowid`; never `REPLACE` rows (changes rowid — `@Upsert` is safe); for locked notes index the title only; for snippet highlighting use `snippet(notes_fts)` or highlight in Kotlin.
DataStore: `val Context.settings by preferencesDataStore("settings")`; `settings.edit { it[KEY] = v }`. Use it for sort order, view mode (list/gallery), default folder, lock settings — not for note data.

## 3. DI — Hilt 2.61 (KSP)
Chosen over Koin 4.2.2 / manual DI because this app is built headless by parallel agents: Hilt fails at **compile time** when a binding is missing (Koin fails at runtime, which nobody will see without a device), and each class is self-registering (`@Inject`, `@HiltViewModel`) so agents don't fight over one module file. Hilt 2.61 + AGP 9.5.3 + KSP 2.3.16 + Kotlin 2.4.21 is build-verified.
```kotlin
@HiltAndroidApp class App : Application()
@AndroidEntryPoint class MainActivity : ComponentActivity()
@Module @InstallIn(SingletonComponent::class) object DbModule { @Provides @Singleton fun db(@ApplicationContext c: Context): AppDb = … }
@HiltViewModel class ListVm @Inject constructor(dao: NoteDao) : ViewModel()
// import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel   ← new home (androidx.hilt:hilt-lifecycle-viewmodel-compose 1.4.0)
```
Pitfalls: Kotlin 2.5.0 breaks it (above); `hilt-navigation-compose` is the Navigation-2 artifact — not needed with Nav3; for assisted args use `hiltViewModel<Vm, Vm.Factory> { it.create(noteId) }` with `@AssistedInject`; in Robolectric tests either use `@Config(application = HiltTestApplication::class)` + `hilt-android-testing`, or bypass Hilt and construct classes directly (cheaper). Fallback if Hilt ever blocks: a hand-written `AppContainer` on `Application`; Koin 4.2.2 exists and is verified on Maven Central.

## 4. Navigation — Navigation 3 (1.2.2 stable)
Both are stable: `navigation-compose` 2.10.2 and Navigation 3 **1.2.2** (18 Nov 2026). Use Nav3: you own the back stack as a plain list (trivial deep stack Folders → Notes → Editor, easy list-detail on tablets later via scene strategies, shared-element support).
```kotlin
@Serializable data object FoldersKey : NavKey
@Serializable data class NotesKey(val folderId: String) : NavKey
@Serializable data class EditorKey(val noteId: String) : NavKey

val backStack = rememberNavBackStack(FoldersKey)
NavDisplay(
    backStack = backStack, onBack = { backStack.removeLastOrNull() },
    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
    entryProvider = entryProvider {
        entry<FoldersKey> { FoldersScreen(onOpen = { backStack.add(NotesKey(it)) }) }
        entry<NotesKey> { key -> NotesScreen(key.folderId) }
        entry<EditorKey> { key -> EditorScreen(key.noteId) }
    })
```
Pitfalls: `rememberViewModelStoreNavEntryDecorator` lives in `lifecycle-viewmodel-navigation3` — without it every entry shares the Activity's ViewModelStore; keys must be `@Serializable` + `NavKey` to survive process death; pass ids, not objects; iOS-style push/pop needs custom `transitionSpec`/`popTransitionSpec`/`predictivePopTransitionSpec` (slide + parallax).

## 5. Rich-text editor — build a custom block editor
**`com.mohamedrejeb.richeditor:richeditor-compose` 1.3.0** (latest; needs compileSdk 37) — inspected the 1.3.0 sources: paragraph types are only `DefaultParagraph`, `UnorderedList`, `OrderedList`, `CodeBlock`. It has span styles (bold/italic/underline/strike/colour/background), headings, nested lists, links, code spans, HTML/Markdown import-export, undo/redo, experimental mention triggers, and an `Image` span that is render-only (comes from HTML/Markdown). It has **no checklists, no block-quote paragraph type, no tables, no attachment blocks**, and its state is a single multi-thousand-line `RichTextState` you cannot extend from outside. An Apple Notes clone needs exactly the missing parts → **do not use it**. (You may borrow its Markdown export ideas.)

**Recommendation: custom block editor** — `LazyColumn` of blocks; each text block is a `BasicTextField(state = TextFieldState, outputTransformation = …)`.

```kotlin
@Serializable enum class ParaStyle { Title, Heading, Subheading, Body, Monospaced }
@Serializable enum class ListKind { None, Bullet, Dash, Numbered, Checklist }
@Serializable data class Span(val start: Int, val end: Int, val kind: SpanKind, val arg: String? = null) // end exclusive
enum class SpanKind { Bold, Italic, Underline, Strike, Highlight /*arg=colour id*/, Link /*arg=url*/ }

@Serializable sealed interface Block { val id: String }                 // id = UUID, stable LazyColumn key
@Serializable data class TextBlock(override val id: String, val text: String, val spans: List<Span> = emptyList(),
    val style: ParaStyle = ParaStyle.Body, val list: ListKind = ListKind.None, val indent: Int = 0,
    val checked: Boolean = false, val quote: Boolean = false) : Block
@Serializable data class AttachmentBlock(override val id: String, val attachmentId: String, val kind: AttKind, val small: Boolean = false) : Block // image, scan, sketch, audio, file
@Serializable data class TableBlock(override val id: String, val rows: List<List<TextBlock>>) : Block
```
Persist `List<Block>` as one JSON column (`kotlinx.serialization`) on the note plus derived `title`, `snippet`, `plainText`, `checklistDone/Total`; attachments in their own table + files in `filesDir/attachments/<id>`.

Runtime: an `EditorState` holding `SnapshotStateList<BlockUi>`, where `TextBlockUi` owns a `TextFieldState`, a `FocusRequester`, and `mutableStateOf` spans/style. Rendering spans:
```kotlin
BasicTextField(state = b.field, textStyle = styleFor(b.style), lineLimits = TextFieldLineLimits.MultiLine(),
    outputTransformation = OutputTransformation { b.spans.forEach { s -> if (s.end <= length) addStyle(s.toSpanStyle(), s.start, s.end) } },
    inputTransformation = b.inputGuard, decorator = { inner -> Row { ListMarker(b); inner() } })
```
`OutputTransformation { addStyle(...) }` compiled against foundation 1.13.1 (verified). If you find `addStyle` unavailable or flaky in some path, the fallback is the `TextFieldValue` API with a `VisualTransformation` returning an `AnnotatedString`.

Known pitfalls and how to handle them:
1. **Span maintenance on edit** — in an `InputTransformation` read `changes` (`getRange`/`getOriginalRange`) and shift/grow/shrink/delete spans; inserting inside or at the end of a span extends it, at the start does not. Keep "pending styles" (bold toggled with collapsed cursor) in editor state and apply to the next insertion.
2. **Enter splits** — in `InputTransformation`, if the change inserts `\n`: remove it, split text + spans at the cursor, insert a new block after (inherits list kind/indent; Title → Body; Heading → Body), focus it at offset 0. Enter on an **empty** list item un-lists (or outdents) instead. Multi-line paste: split into many blocks in one go.
3. **Backspace at start merges** — a soft keyboard sends no key event when the field is empty/at 0. Reliable trick: keep an invisible sentinel (`\u200B`) at index 0 of every text block; when a change removes it, treat as "backspace at start": first clear list/indent/quote, else merge into the previous text block (cursor at old length) or select/delete a previous attachment. Strip the sentinel in the model, clamp selection ≥ 1, and remember it in all span offsets (+1). Also handle `Key.Backspace` in `onPreviewKeyEvent` for hardware keyboards.
4. **Focus handoff** — a block scrolled out of a `LazyColumn` is disposed, so `FocusRequester.requestFocus()` throws / no-ops. Keep `pendingFocus = (blockId, offset)` in state; `scrollToItem` first, then request focus from a `LaunchedEffect` inside the item when it composes; set selection via `field.edit { selection = TextRange(offset) }`. Request focus in the same frame as the split to stop the IME flickering closed; never clear focus in between.
5. **IME composing region** — never replace a `TextFieldState`'s text from outside while `field.composition != null` (breaks swipe typing / CJK / autocorrect). Do structural edits inside `InputTransformation` or `edit {}` and avoid recreating the state object (key the item by block id so it is not rebuilt on recomposition).
6. **Selection across blocks** — not supported by separate text fields. Ship v1 without it (same as most block editors): formatting applies to the selection inside one block, or to whole-block paragraph style. Provide "Select All" + a block-level multi-select mode later if needed.
7. **Performance** — debounce saves (≈400 ms `snapshotFlow` on text + spans → serialise → Room); give `LazyColumn` stable `key = id` and `contentType`; don't hoist per-keystroke text into ViewModel `StateFlow`.
8. **Numbered lists** — compute ordinals at render time from preceding siblings of same kind/indent (never store numbers).
9. **Checklists** — marker is a separate clickable composable in the decorator; optional "move checked to bottom" setting; keep 44dp touch target without stealing text taps.
10. **Tables** — each cell is a mini text block; fixed column count per table, horizontal scroll; Tab/Enter moves between cells. Lowest priority feature.
11. **Undo/redo** — per-field `undoState` only covers text; for structural undo keep a ring buffer of document snapshots (cheap: immutable block list).
12. **Links** — `Link` span rendered underlined; taps on an editable field place the cursor, so open links via a popover/long-press rather than `LinkAnnotation`.
13. **Title** — first block defaults to `ParaStyle.Title`; note title = its text.

## 6. Drawing — androidx.ink 1.0.0
Stable since 17 Dec 2025 (1.1.0 is at alpha14); minSdk 23, minCompileSdk 35. Use it over Canvas + `Path`: low-latency front-buffer rendering, pressure/tilt, stock brushes (`pressurePen`, `marker`, `highlighter`), and geometry for a stroke eraser. Compiled here:
```kotlin
val brush = Brush.createWithColorIntArgb(StockBrushes.pressurePen(), 0xFF000000.toInt(), /*size*/5f, /*epsilon*/0.1f)
Box {
    Canvas(Modifier.fillMaxSize()) { drawIntoCanvas { c -> finished.forEach { renderer.draw(c.nativeCanvas, it, Matrix()) } } }
    InProgressStrokes(defaultBrush = brush, onStrokesFinished = { finished += it })        // androidx.ink.authoring.compose
}
val renderer = CanvasStrokeRenderer.create()                                               // androidx.ink.rendering.android.canvas
// serialise (ink-storage): gzip-compressed proto of the inputs
fun encode(s: Stroke) = ByteArrayOutputStream().also { s.inputs.encode(it) }.toByteArray()
fun decode(b: ByteArray, brush: Brush) = Stroke(brush, StrokeInputBatch.decode(ByteArrayInputStream(b)))
```
Storage: one sketch attachment = file/table of strokes `{inputsBlob, brushFamilyId, colorArgb, size, epsilon}` (stable 1.0.0 serialises inputs only; store brush params yourself — `BrushFamily.encode` exists too) **plus a rendered PNG** for the note body, widgets, PDF export and future web view.
Pitfalls: ink ships native `.so` libraries — Robolectric tests must not touch encode/decode/rendering (keep stroke code behind an interface); finished strokes are handed to you and removed from the wet layer on the same frame, so add them to your dry canvas immediately; eraser = `stroke.shape` intersection tests from `ink-geometry`. Fallback if ink misbehaves: Compose `Canvas` + `pointerInput` collecting `Path`s (no pressure, more latency).

## 7. Document scanning — ML Kit Document Scanner 16.0.0
`com.google.android.gms:play-services-mlkit-document-scanner:16.0.0` (GA). Google Play services delivers the whole UI (edge detection, crop, filters); ~300 KB in-app; needs ≥ 1.7 GB RAM; no CAMERA permission in your manifest.
```kotlin
val opts = GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(true).setPageLimit(20)
    .setResultFormats(RESULT_FORMAT_JPEG, RESULT_FORMAT_PDF).setScannerMode(SCANNER_MODE_FULL).build()
val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
    val res = GmsDocumentScanningResult.fromActivityResultIntent(r.data)
    res?.pages?.forEach { copyIntoAttachments(it.imageUri) }; res?.pdf?.uri
}
GmsDocumentScanning.getClient(opts).getStartScanIntent(activity)
    .addOnSuccessListener { launcher.launch(IntentSenderRequest.Builder(it).build()) }
    .addOnFailureListener { fallbackToCamera() }
```
Pitfalls: result URIs are temp files — copy immediately; first use may download the module. **Fallback without Play services** (failure listener / `GoogleApiAvailability`): `ActivityResultContracts.TakePicture()` into a `FileProvider` URI and store as a plain image ("Take Photo"), optionally a simple manual crop. Don't build custom edge detection for v1.

## 8. Audio recording, playback, transcription
- **Record:** platform `MediaRecorder(context)` → AAC in `.m4a` (`AudioSource.MIC`, `OutputFormat.MPEG_4`, `AudioEncoder.AAC`, 44.1 kHz, 96–128 kbps); `maxAmplitude` polled ~20×/s gives the waveform; `RECORD_AUDIO` runtime permission. For recording with the screen off add a foreground service of type `microphone`; v1 can simply keep recording in-screen.
- **Playback:** Media3 **1.11.1** `ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(uri)); prepare(); play() }`; position via polling `currentPosition`. (`MediaPlayer` works too; ExoPlayer gives speed control and saner state.)
- **Transcription — be realistic:**
  - `SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)` (API 31+, check `isOnDeviceRecognitionAvailable`) transcribes the **live mic**, needs the language pack installed, and competes with `MediaRecorder` for the mic on many devices — simultaneous record + transcribe is unreliable. Feeding a file via `EXTRA_AUDIO_SOURCE` (API 33+) depends on the recogniser implementation.
  - **ML Kit GenAI Speech Recognition exists**: `com.google.mlkit:genai-speech-recognition:1.0.0-beta1` (verified on Google Maven; minSdk 26; beta, no SLA). Basic mode: API 31+ devices; advanced mode: Gemini Nano/AICore devices (Pixel 10/11, Galaxy S26-class). Accepts mic, **files/URIs** (m4a/mp3/wav/flac/ogg) or a PCM pfd: `SpeechRecognition.getClient(speechRecognizerOptions { locale = Locale.US; preferredMode = Mode.MODE_ADVANCED })`, `checkStatus()` → download if `DOWNLOADABLE`, `startRecognition(speechRecognizerRequest { audioSource = AudioSource.fromFile(file) }).collect { … }`. Not in the catalog above and **not build-tested**; add as `mlkit-genai-speech = { module = "com.google.mlkit:genai-speech-recognition", version = "1.0.0-beta1" }`.
  - **Recommendation:** ship record + playback first. Add transcription as an optional post-recording step ("Transcribe") using ML Kit GenAI from the saved file, hidden when `checkStatus()` says unavailable. Skip `SpeechRecognizer`.

## 9. Lock — androidx.biometric 1.4.0 + Android Keystore
`biometric` and `biometric-compose` **1.4.0** went stable 2 Dec 2026 (AAR minSdk 24). New Activity-Result style API (no FragmentActivity needed), compiled here:
```kotlin
val launcher = rememberAuthenticationLauncher { r -> if (r is AuthenticationResult.Success) unlock(r.crypto) }
launcher.launch(AuthenticationRequest.biometricRequest("Unlock note", AuthenticationRequest.Biometric.Fallback.DeviceCredential) {
    setMinStrength(AuthenticationRequest.Biometric.Strength.Class2)
})
```
**`androidx.security:security-crypto` is deprecated — confirmed**: 1.1.0-alpha07/beta01 notes say "Deprecated all APIs in favour of existing platform APIs and direct use of Android Keystore" (1.1.0 stable, July 2025, is the final form). Use the Keystore directly:
```kotlin
fun key(): SecretKey { val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(ALIAS, PURPOSE_ENCRYPT or PURPOSE_DECRYPT).setBlockModes(BLOCK_MODE_GCM)
            .setEncryptionPaddings(ENCRYPTION_PADDING_NONE).setKeySize(256).build()); generateKey() } }
fun encrypt(p: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key()); iv + doFinal(p) }       // 12-byte IV prefix
fun decrypt(b: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)); doFinal(b, 12, b.size - 12) }
```
Design: locked note → `blocksJson` and `plainText` stored encrypted (`isLocked = 1`, title stays clear like Apple Notes, FTS row holds title only, list shows a lock icon, widget hides content). v1: app-level gate (biometric prompt, then decrypt with a non-auth-bound key) — simple and robust. Hardening: `setUserAuthenticationRequired(true)` + `setUserAuthenticationParameters(30, AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL)` (compiles; then you need Class3 and must handle `KeyPermanentlyInvalidatedException` when biometrics change — which makes notes unrecoverable unless a password-derived wrap key exists).
Pitfalls: AndroidKeyStore is absent in Robolectric — hide crypto behind an interface with a fake for tests; Keystore keys never leave the device, so for cloud sync a **passphrase-derived key** (PBKDF2/Argon2) must wrap the note key — plan the `Cipher` interface for that now; set `FLAG_SECURE` on locked-note screens.

## 10. Glass / blur — Haze 2.3.0 (`haze` + `haze-blur` + `haze-blur-materials` + `haze-glass`)
Haze 2.x split into modules and **renamed the API** (1.x `hazeEffect`/`hazeChild` snippets found online are wrong): `Modifier.hazeBlur(...)` and a new **`Modifier.hazeGlass(...)`** liquid-glass effect (refraction, specular rim, chromatic aberration, press/hover response, merging glass containers). minSdk 24, minCompileSdk 37. Compiled here:
```kotlin
val haze = rememberHazeState()
val glass = remember { GlassStyle.regular.then { shape(RoundedCornerShape(28.dp)); tint(Color.White.copy(alpha = .12f)) } } // remember it: styles compare by identity
Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().hazeSource(haze)) { … }                               // content that gets blurred
    Box(Modifier.fillMaxWidth().height(96.dp)                                               // iOS-style fading top bar
        .hazeBlur(HazeInput.Sources(haze), CupertinoMaterials.thin().then { progressive(HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f)) }))
    Row(Modifier.align(Alignment.BottomCenter).padding(16.dp).height(56.dp)                 // floating glass toolbar
        .hazeGlass(input = HazeInput.Sources(haze), style = glass)) { … }
}
```
Other knobs: `HazeBlurStyle { blurRadius(24.dp); noiseFactor(..); colorEffects(listOf(HazeColorEffect.tint(c))); fallbackColorEffect(..); mask(..) }`, `GlassStyle.clear`, `Modifier.hazeGlassContainer(mergeDistance)` + `groupKey` for buttons that merge like iOS 26, `pressed { }` responses, `LocalGlassStyle`/`LocalHazeBlurStyle`.
**Fallback by API level is built in** (read from the 2.3.0 sources + docs): API 33+ full RuntimeShader glass and progressive blur; API 31–32 RenderEffect blur with a "limited" glass renderer (lighting/edges approximated, no refraction); **API ≤ 30 translucent scrim** (blur there is experimental opt-in — leave it off). So one code path covers minSdk 26; tune `fallbackColor(...)` / `fallbackColorEffect(...)` so the scrim is opaque enough for legibility.
Pitfalls: the blurred content must **not** be an ancestor of the glass element (source and effect are siblings in a `Box`); keep all haze artifacts on the same version; a `hazeSource` for a text editor re-captures on every keystroke — fine for small bars, but avoid giant glass surfaces over a typing area; Robolectric screenshots will show the scrim/fallback, not real blur.

Alternatives checked:
- **Kyant `io.github.kyant0:backdrop` 2.0.2** (repo Kyant0/AndroidLiquidGlass, Apache-2.0, ~4.8k★, now KMP; AAR minSdk 21, **needs compileSdk 37.2**). API (compiled): `val backdrop = rememberLayerBackdrop()`; `Modifier.layerBackdrop(backdrop)` on the content; `Modifier.drawBackdrop(backdrop, shape = { RoundedCornerShape(28.dp) }, effects = { vibrancy(); blur(8f * density); lens(16f * density, 32f * density) }, onDrawSurface = { drawRect(Color.White.copy(alpha = .2f)) })`. Most convincing lens look, but `blur()` silently no-ops below API 31 and `lens()` below 33 (you supply the scrim yourself), no ready components (copy LiquidButton/Slider/BottomTabs from its demo), single maintainer. Keep as plan B for a hero element (e.g. tab bar) if `hazeGlass` doesn't look right.
- **`io.github.fletchmckee.liquid:liquid` 1.1.1** — exists (minSdk 23, minCompileSdk 36); smaller project; not evaluated further.
- Plain `Modifier.blur` / `RenderEffect` — blurs the element itself, not what is behind it; not a backdrop solution.

## 11. Widgets — Glance 1.2.0
`androidx.glance:glance-appwidget:1.2.0` (+ `glance-material3` for `GlanceTheme`), stable; minSdk 23.
```kotlin
class NotesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val notes = EntryPointAccessors.fromApplication<WidgetEntryPoint>(context).repo().recent(5)   // Hilt entry point
        provideContent { GlanceTheme { LazyColumn { items(notes) { Text(it.title, GlanceModifier.clickable(actionStartActivity(openNoteIntent(it.id)))) } } } }
    }
}
class NotesWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = NotesWidget() }
```
Manifest `<receiver>` with `android.appwidget.action.APPWIDGET_UPDATE` + `@xml/notes_widget_info`. Call `NotesWidget().updateAll(context)` after saves. Widgets to offer: folder/recent notes list, single pinned note, quick-note button (deep link to a new note). Pitfalls: Glance composables are a separate set (`androidx.glance.*`, no blur/glass, RemoteViews limits); never show locked-note content.

## 12. Images, picker, camera
- **Coil 3.7.0** `io.coil-kt.coil3:coil-compose` — `AsyncImage(model = file, contentDescription = null)`. Local files need no network artifact (add `coil-network-okhttp` only when sync lands). Needs compileSdk 37.
- **Photo picker** (no permission): `rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris -> }` → `launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))`. Copy the stream into app storage immediately (URI grants are temporary).
- **Camera:** `ActivityResultContracts.TakePicture()` with a `FileProvider` URI (declare provider + `<paths>`); no CAMERA permission unless the manifest declares it. CameraX (1.7.0 stable) is unnecessary for v1.
- Store originals in `filesDir/attachments/<uuid>.<ext>` and a downscaled thumbnail for list rows.

## 13. Export / share / print
- **PDF:** platform `android.graphics.pdf.PdfDocument` (A4 = 595×842 pt): `startPage(PageInfo.Builder(595, 842, n).create())`, draw text with `StaticLayout` built from the same block → `AnnotatedString`/`Spannable` mapping, draw images/sketch PNGs with `drawBitmap`, paginate by measured height, `writeTo(FileOutputStream)`; share through `FileProvider` + `Intent.ACTION_SEND`.
- **Print:** `(getSystemService(PRINT_SERVICE) as PrintManager).print(title, adapter, null)` with a `PrintDocumentAdapter` that reuses the PDF renderer (`onLayout` → page count, `onWrite` → write the PdfDocument). Needs an Activity context.
- **Markdown:** hand-written serializer over blocks (≈100 lines): `# `/`## `/`### `, `**b**`, `*i*`, `~~s~~`, `<u>`, `==hl==`, `- `, `1. `, `- [ ]`/`- [x]`, `> `, pipe tables, `![](attachments/x.jpg)`; indent = 2–4 spaces per level. Also plain-text share (`ACTION_SEND text/plain`). No library needed.

## 14. Sync-ready local schema (for Cloudflare Workers + D1 later)
Rules that prevent a painful migration:
- **TEXT primary keys generated on device** — UUIDv7 (time-ordered) or ULID. Never autoincrement ids. Foreign keys reference these ids.
- On every syncable table (`notes`, `folders`, `attachments`, `tags`/`note_tags`): `createdAt`, `updatedAt` (epoch ms UTC), **`deletedAt` tombstone** (soft delete; "Recently Deleted" for 30 days falls out for free via a separate `trashedAt`), `rev` (server-assigned change sequence, null until synced), `dirty` (0/1 local change pending), optional `deviceId`.
- Never hard-delete syncable rows locally until the server has acknowledged the tombstone. All list queries filter `deletedAt IS NULL`.
- Attachments: row = metadata (`id, noteId, kind, mime, size, sha256, localPath, remoteKey, uploadState`); bytes go to R2 later, D1 only holds metadata.
- Note body = one JSON column (`blocksJson`) + derived columns (`title`, `snippet`, `plainText`). D1 is SQLite, so the same DDL works server-side.
- **Conflict policy: per-field LWW on note metadata** (`folderId`, `pinned`, `isLocked`, `title` each compared by their own `…UpdatedAt` or by a single row `updatedAt` if you want it simpler) and **per-note LWW on the body, with a "conflicted copy" safety net** (if both sides changed the body since the last common `rev`, keep the newer as the note and save the other as "Title (conflict)"). Because blocks carry stable ids, you can later upgrade the body merge to per-block LWW without a schema change. **Skip CRDTs** (Automerge/Yjs): single-user multi-device notes rarely edit the same note concurrently, and CRDTs would dictate the whole editor model and bloat D1 rows.
- Sync protocol to aim for: `GET /changes?since=<rev>` (pull rows with `rev > since`, tombstones included) and `POST /changes` (push dirty rows; server assigns monotonically increasing `rev`, rejects/merges if base `rev` is stale). Store `lastPulledRev` in DataStore. Use server `rev` for ordering, not device clocks; use `updatedAt` only as the LWW tiebreaker.
- Locked notes: sync ciphertext only; key wrapped by a passphrase-derived key (see §9).
- WorkManager 2.12.0 (+ `androidx.hilt:hilt-work`) is in the catalog for the future sync worker; don't wire it in v1.

## 15. Testing — what is cheap here (all verified headless)
- **Plain JVM unit tests** (JUnit 4.13.2, Truth 1.4.5, Turbine 1.2.1, coroutines-test 1.11.0): block model, span shifting, split/merge, Markdown export, list numbering, FTS query builder, LWW merge. Put the bulk of logic here.
- **Robolectric 4.18.1** (`@RunWith(AndroidJUnit4::class)`, `@Config(sdk = [36])`; it downloads `android-all` for SDK 36 from Maven Central on first run — worked through the proxy): **Room in-memory + FTS4** (`Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).allowMainThreadQueries().build()`), DataStore, ViewModels.
- **Compose UI tests on Robolectric**: `createComposeRule()` (use the `v2` import), `onNodeWithText(...).assertIsDisplayed()`, `performTextInput` — works with `debugImplementation(libs.compose.ui.test.manifest)` and `isIncludeAndroidResources = true`.
- **Roborazzi 1.82.0** screenshots: `@GraphicsMode(GraphicsMode.Mode.NATIVE)` + `compose.onRoot().captureRoboImage("…png")`; images are only written with `./gradlew recordRoborazziDebug` (or `-Proborazzi.test.record=true`); `verifyRoborazziDebug` diffs. Useful for agents to *look at* the UI without an emulator — but blur/glass render as fallback scrims.
- Not runnable here: emulator/instrumented tests, Play-services flows (scanner), biometrics, Keystore, ink native code, mic. Put those behind interfaces and fake them.
- Test run cost: `:app:testDebugUnitTest` cold ≈ 4 min including compile; use `--tests` filters.

## Sources
Maven metadata (dl.google.com/dl/android/maven2, repo.maven.apache.org/maven2), AAR `aar-metadata.properties`/manifests and `-sources.jar`s for haze 2.3.0, backdrop 2.0.2, richeditor 1.3.0, ink 1.0.0, biometric 1.4.0, navigation3 1.2.2; services.gradle.org/versions; and
- https://developer.android.com/build/releases/gradle-plugin (AGP 9.5: Gradle ≥ 9.6.0, build-tools 36.0.0, max API 37)
- https://developer.android.com/build/migrate-to-built-in-kotlin
- https://kotlinlang.org/docs/whatsnew25.html (Kotlin 2.5.0: 2 Dec 2026, Gradle 8.14–9.8.1)
- https://developer.android.com/jetpack/androidx/releases/room3 , /navigation3 , /ink , /biometric , /security
- https://chrisbanes.github.io/haze/latest/ and /blur/usage/
- https://github.com/Kyant0/AndroidLiquidGlass , https://kyant.gitbook.io/backdrop
- https://github.com/MohamedRejeb/compose-rich-editor
- https://developers.google.com/ml-kit/vision/doc-scanner/android
- https://developers.google.com/ml-kit/genai/speech-recognition/android
