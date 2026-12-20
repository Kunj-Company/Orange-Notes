# Apple Notes on iPhone — feature & UI inventory for "Orange Notes" (Android clone)

Researched 20 Dec 2026. Everything here is paraphrased; nothing is quoted at length.

**Current version.** The iPhone User Guide's default version is **iOS 27** (version picker: iOS 27, 26, 18, 17, 16…). Press coverage mentions iOS 27.3 as the newest point release in mid-December 2026. iOS 26 (Sept 2025) introduced Liquid Glass; iOS 27 refined it and added a handful of Notes features.

**Confidence markers used below**

| Marker | Meaning |
|---|---|
| **[A]** | Confirmed from Apple's iPhone User Guide (iOS 27 edition) or an Apple Support article / Apple HIG |
| **[P]** | Confirmed from press (MacRumors, 9to5Mac, MacStories, Gadget Hacks, iGeeksBlog, Geeky Gadgets) |
| **(unverified)** | From general product knowledge of earlier iOS versions; not confirmed against an iOS 27 source in this research pass. Check on a real device before treating as exact. |

Exact UI labels are written in **bold**. Apple's guide names buttons by role (e.g. "Folder Actions button", "Note Actions button"); both are drawn as an ellipsis "…" in a circle.

---

## 1. Screen map & navigation

Navigation is a simple three-level push stack: **Folders → Notes list → Note editor**. There is no tab bar. Back is a chevron button at top-left (or an edge swipe).

### 1.1 Folders screen (root)

Top to bottom:

1. **Top bar (floating glass buttons over content).** Right: **Edit** [A] and the **New Folder** button (folder-with-plus icon) [A names the button; its position at top-right in iOS 26+ is (unverified) — in iOS 18 it sat bottom-left].
2. **Large title "Folders"** (collapses into the top bar on scroll).
3. **Shared** row at the very top when any shared notes exist — a system smart folder collecting everything shared with/by you; got a new icon in iOS 27 [P].
4. **One section per account**, each with a header (**iCloud**, **On My iPhone**, Gmail, etc.) and a disclosure chevron to collapse the section (unverified for chevron). Rows inside, in order:
   - **Quick Notes** (only if any exist) [A]
   - **All iCloud** (only when the account has more than one folder) (unverified)
   - **Notes** (the default folder; cannot be renamed or deleted)
   - **Math Notes** (appears once Math Notes were made in Calculator) [A]
   - User folders, alphabetical, with nested subfolders indented under a parent that has its own expand/collapse chevron
   - Smart Folders (gear-style folder icon) mixed in with user folders
   - **Recently Deleted** (trash icon; hidden when empty) [A]
5. **Tags** section at the bottom: a wrap-layout of rounded chips — **All Tags** first, then one chip per tag (`#name`) [A].
6. **Bottom floating bar (Liquid Glass):** a pill-shaped **Search** field with a microphone, visible at all times [P], and the **New Note** (compose: square-and-pencil) button to its right [P].

Row anatomy: yellow-tinted folder glyph · folder name · right-aligned note count in secondary colour · chevron. Rows sit in an inset grouped list (rounded card on a grey grouped background).

Interactions:
- Tap row → notes list.
- Touch and hold a folder → context menu (see §2.2).
- Swipe left on a folder → **Delete** (red trash) [A]; additional swipe buttons for share/move are (unverified).
- Drag a folder onto another → becomes a subfolder [A].
- **Edit** mode: reorder handles, a "…" button per folder with its actions, tags become renamable/deletable; finish with the **Done** checkmark [A].

### 1.2 Notes list (inside a folder)

Top to bottom:

1. **Top bar:** back chevron (left); **Folder Actions** "…" button (right) [A]; a share/collaborate button also appears for shareable folders [A]. If any locked notes are currently unlocked, a **Lock Now** control appears at the top of the list [A].
2. **Large title** = folder name; a small note-count line sits under/near it in iOS 26+ ("N Notes") [P says the folder shows a count; exact position (unverified)]. In iOS 18 the count was centred in the bottom toolbar.
3. **Pinned** section (header **Pinned** with a collapse chevron) [P for collapse].
4. Date-grouped sections (see §3.2) or one flat list.
5. **Bottom floating bar:** Search pill + **New Note** button at bottom-right [P].

Two layouts, switched from Folder Actions [A]:
- **List view** (default): inset grouped rows, each row = title, date + snippet line, optional folder line, optional thumbnail.
- **Gallery view**: grid of note thumbnails (rendered miniature of the note's content) with the title and date centred underneath; 2 columns on a small phone, 3 on larger phones (column counts unverified). Locked notes show a padlock tile.

### 1.3 Note editor

1. **Top bar (floating glass):** back chevron (left). Right cluster: **Undo** / **Redo** arrows [A mentions an Undo button at the top; exact grouping (unverified)], **Share** (square-with-arrow) [A], **Note Actions** "…" [A], and — while the keyboard is up — a **Done** button drawn as a white checkmark on a yellow-tinted glass circle [A, HIG screenshots]. On a shared note, a **Collaborate** button (people glyph/avatars) replaces/joins Share [A].
2. **Body:** an edit-timestamp line centred at the top in small grey text (e.g. "20 December 2026 at 10:42"); tapping toggles created/edited (unverified). Then the note content, first line styled as Title by default.
3. **Bottom:** when the keyboard is hidden, a floating glass toolbar; when the keyboard is visible, the same toolbar rides directly above it. A **New Note** button remains available at bottom-right inside a note [P].

### 1.4 Search

- Entry: tap the bottom Search pill on Folders or the notes list [A, P]. The field expands, the keyboard appears, **Cancel/close (X)** dismisses.
- Before typing: a **Suggested** list of tappable filters. Apple confirms the pattern with **Notes with Drawings** [A]; the full set is: **Shared Notes, Locked Notes, Notes with Checklists, Notes with Tags, Notes with Drawings, Notes with Scanned Documents, Notes with Attachments** (unverified list/order). Choosing one inserts a filter token; further typing refines it [A].
- Results: a **Top Hits** section, then **Notes**, then **Attachments** [P for Top Hits; rest unverified]. Each result row shows title, snippet with the match highlighted in the accent colour, and the folder name.
- Scope: typed text, handwriting, tags, objects recognised inside images, and text inside scans [A]. Locked notes appear by title only [A].
- Scope toggle between the current folder/account and all accounts (unverified).

### 1.5 Attachments browser

Folder Actions → **View Attachments** [A]. A full-screen grid grouped by type — **Photos & Videos, Scans, Documents, Audio, Maps, Websites** — each with **Show All** (section names unverified). Attachments from locked notes are excluded [A]. Touch and hold a thumbnail → **Show in Note** [A].

### 1.6 Recently Deleted

A normal notes list with these differences [A]:
- Notes are read-only; tapping inside one offers **Recover** [A].
- Swipe left → **Move** (restore to a folder) or **Delete** → confirm **Delete Note** (permanent) [A].
- Kept for 30 days; an explanatory footer states this (footer unverified). Up to 40 days was quoted in older versions (unverified).
- Folder is hidden when empty [A].
- Deleting someone else's shared note just removes it from your list; it does not go here [A].
- **Edit / Select** → **Delete All** / **Move All** in the bottom bar (unverified).

### 1.7 Settings

No in-app settings screen. Everything lives in the system Settings app → **Apps → Notes** [A]. Full list in §7.7. An Android clone should provide its own in-app Settings screen reachable from the Folders screen.

---

## 2. Folders

### 2.1 System folders

| Folder | Behaviour |
|---|---|
| **Shared** | Top of Folders; auto-collects shared notes/folders; only shown when sharing exists [P] |
| **Quick Notes** | Notes created via Quick Note; can't be locked while here; moving one out turns it into a normal note [A] |
| **All iCloud** (or **All [Account]**) | Virtual union of every folder in that account (unverified) |
| **Notes** | Default destination; permanent |
| **Math Notes** | Notes created from Calculator's Math Notes [A] |
| **Recently Deleted** | 30-day trash [A] |

Accounts: iCloud, **On My iPhone** (local-only, off by default, enabled in Settings), plus Exchange/Google/Yahoo/IMAP accounts with reduced features [A].

### 2.2 Folder operations [A unless marked]

- **Create:** New Folder button → pick account if several → **New Folder** → type name → Done. The same sheet offers **Make Into Smart Folder**.
- **Subfolder:** drag a folder onto another, or touch-and-hold → move.
- **Rename:** touch and hold → **Rename**.
- **Move/reorder:** touch and hold, then drag.
- **Delete:** swipe left → trash, or touch and hold → **Delete**. Contents go to Recently Deleted.
- Touch-and-hold menu, typical order (unverified): **Share Folder**, **Move This Folder**, **Rename**, **New Folder** (creates a child), **Show Folder Activity** (shared folders [A]), **Delete**. Smart Folders show **Edit Smart Folder** and **Delete** [A].
- Nesting depth: several levels allowed (limit unverified).

### 2.3 Smart Folders

- Create: New Folder → name → **Make Into Smart Folder** → choose filters → choose whether notes must match **all** or **any** of them [A].
- Also: from a tag view, Folder Actions → **Create Smart Folder**; from a normal folder, Folder Actions → **Convert to Smart Folder** (its notes move to **Notes** and receive a tag named after the folder; irreversible; not allowed for shared folders, folders with subfolders, or folders holding locked notes) [A].
- Edit: touch and hold → **Edit Smart Folder** → **Manage Smart Folder** [A].
- Filter sheet layout: **Enabled Filters** on top, **Select Filters** below [P].

Filters and options [P, from iOS 16 coverage; still the documented set]:

| Filter | Options |
|---|---|
| **Tags** | Any Tag · Any Selected Tag · All Selected Tags · No Tags |
| **Date Created** | Today · Yesterday · Last 7 Days · Last 30 Days · Last 3 Months · Last 12 Months · Custom (relative range, specified range, on a date, before a date, after a date) |
| **Date Edited** | same as Date Created |
| **Shared** | With Anyone · With Specific People · Not Shared |
| **Mentions** | Me · Anyone · Specific People · No Mentions |
| **Checklists** | Any · Unchecked · Checked · No Checklists |
| **Attachments** | Any · Photos & Videos · Scans · Drawings · Maps · Websites · Audio · Documents · No Attachments |
| **Folders** | Include selected · Exclude selected |
| **Quick Notes** | Include · Exclude |
| **Pinned Notes** | Include · Exclude |
| **Locked Notes** | Include · Exclude |

Smart Folders are saved searches: you can't drag notes in, and creating a note inside one applies the tag filter automatically where possible (unverified).

### 2.4 Tags [A]

- Type `#` + name, then space (or return) to activate. An active tag turns the accent colour (yellow). Controlled by the **Auto Convert to Tag** setting.
- One word only; hyphens, underscores and digits allowed.
- While typing after `#`, existing tags are suggested in the bar above the keyboard.
- Tags may appear anywhere in the body, including the title; a note may carry many.
- Handwritten tags: tap the underlined handwriting → **Convert to tag**.
- A tagged note can't be locked, and a locked note can't be tagged.
- **Tag browser:** the **Tags** section at the foot of Folders. **All Tags** shows every tagged note. Tap one or more chips to filter; tapping a chip again cycles it to excluded (drawn struck-through). When several are selected, choose all-match vs any-match.
- A tag disappears from the browser once no note uses it.
- Touch and hold a chip → **Rename Tag** / **Delete Tag** (confirm with **Rename** / **Delete**). Deleting strips it from all notes and Smart Folders.
- Bulk: Folder Actions → **Select Notes** → select → **Tags** → tick tags → confirm.

---

## 3. Notes list

### 3.1 Sorting [A, P]

Folder Actions → **Sort By**:
- **Default (Date Edited)** — follows the global setting
- **Date Edited**
- **Date Created**
- **Title**
- Direction: **Newest First / Oldest First** for dates; **Ascending / Descending** for title

Global default: Settings → Notes → **Sort Notes By** (Date Edited · Date Created · Title).

### 3.2 Grouping by date

On by default. Per folder: Folder Actions → **Group By Date** → **Default (On) / On / Off** [A, P]. Global: **Group Notes By Date** toggle.

Section headers, in order (applies when sorted by a date; uses whichever date the sort uses):

1. **Pinned**
2. **Today**
3. **Yesterday**
4. **Previous 7 Days**
5. **Previous 30 Days**
6. Month names for the rest of the current year (**October**, **September**, …)
7. Year numbers for older notes (**2025**, **2024**, …)

Today/Yesterday/Previous 30 Days/month-year headers are press-confirmed [P]; **Previous 7 Days** and the exact month-then-year format are (unverified). When sorted by Title there are no date sections.

### 3.3 Pinning

- Swipe right on a row → pin button; or touch and hold → **Pin Note**; or Note Actions → **Pin** inside the note [A].
- Pinned notes float in the **Pinned** section at the top of that folder, with a small pin glyph. Section is collapsible [P].
- Unpin the same way (**Unpin Note**). Pins sync per account.

### 3.4 Swipe actions

| Direction | Action | Icon | Colour |
|---|---|---|---|
| Swipe **right** (leading) | Pin / Unpin [A] | pin / pin-slash | orange (unverified) |
| Swipe **left** (trailing), rightmost | Delete [A] | trash | red |
| Swipe left, middle | Move [A] | folder | purple (unverified) |
| Swipe left, leftmost | Share / collaborate | person-plus or share | blue (unverified) |

A full swipe commits the outermost action (pin on the right-swipe, delete on the left-swipe) (unverified). In iOS 26+ the buttons render as circular glass buttons rather than full-height coloured slabs (unverified).

### 3.5 Touch-and-hold (context) menu on a note

Shows a rounded preview of the note above a menu. Items (order unverified; **Pin Note**, **Move**, **Delete** are Apple-confirmed labels):

1. **Pin Note** / **Unpin Note**
2. **Lock Note** / **Remove Lock** [P]
3. **Share Note**
4. **Send a Copy**
5. **Move**
6. **Delete** (red)

### 3.6 Row contents (list view)

- **Line 1:** title, bold/semibold, one line, truncated. An **orange dot** precedes it when a shared note has unseen changes [A].
- **Line 2:** date then snippet, secondary grey. Date format: time for today (e.g. 10:42), **Yesterday**, weekday name within the last week, otherwise short date (unverified). Snippet = the first non-empty body line after the title; **No additional text** when empty (unverified).
- **Line 3 (conditional):** small folder glyph + folder name, shown in aggregate views (All iCloud, tag results, search, Smart Folders) (unverified).
- **Right side:** square rounded thumbnail of the first image/scan/drawing attachment.
- **Locked note:** padlock glyph; snippet replaced by **Locked**; title stays visible [A].
- **Shared note:** small people glyph beside the date line (updated in iOS 27) [P].
- **Empty title:** **New Note** (unverified).

### 3.7 Note-count footer

Shows "N Notes" (singular "1 Note", empty "No Notes"). Centred in the bottom toolbar through iOS 18; relocated near the title in iOS 26+ (position unverified) [P confirms a count is shown].

### 3.8 Multi-select

Folder Actions → **Select Notes** [A]. Rows gain circular checkboxes; two-finger drag selects a range (unverified). Bottom bar:
- With nothing selected: **Move All**, **Delete All** (unverified)
- With a selection: **Move** (folder button) [A], **Tags** [A], **Delete**; plus pin/share where applicable (unverified)

### 3.9 Folder Actions "…" menu — full list

Order approximate (unverified); labels Apple-confirmed where marked:

- **View as Gallery** / **View as List** [A]
- **Select Notes** [A]
- **View Attachments** [A]
- **Share Folder** / **Manage Shared Folder** [A]
- **Add Folder** (user folders)
- **Move This Folder**
- **Rename**
- **Convert to Smart Folder** [A] — or **Create Smart Folder** in tag views [A]
- **Sort By** ▸ [A]
- **Group By Date** ▸ [A]

---

## 4. Editor

### 4.1 Title

- The first line of the note is the title — there is no separate title field [A].
- A new note's first line starts in the style chosen by **New Notes Start With** (default **Title**); pressing return drops to **Body**.
- For handwriting-only notes, the first handwritten line is recognised and proposed as the title; edit via **Edit** at the top of the note [A].
- Empty note → shown as **New Note** in the list; an untouched empty note is discarded on exit (unverified).

### 4.2 Paragraph styles

Chips in the Format panel, in order: **Title · Heading · Subheading · Body · Monostyled** [A/P for names]. Plus list styles and block quote:

- **Bulleted list** (•), **Dashed list** (–), **Numbered list** (1.)
- **Block quote** — indented text with a vertical bar down the leading edge
- **Checklist** (separate toolbar button)

Auto-format while typing (unverified): `* `, `- `, or `1. ` at line start begins the matching list; return on an empty list item ends the list.

### 4.3 Inline styles

- **Bold**, *Italic*, Underline, Strikethrough [P]
- **Highlight / colour:** five fixed colours — **purple, pink, orange, mint, blue** — no custom colours [P]. The colour tints both the glyphs and a soft background behind them; there is no text-colour-only mode [P]. Works on headings and combines with bold/italic [P].
- No font family or font-size picker on iPhone.

### 4.4 Indentation

Indent/outdent buttons in the Format panel and in the adaptive toolbar when several lines are selected [P]. On list/checklist items, swipe right on the item to indent and left to outdent [A].

### 4.5 Checklists [A unless marked]

- Toolbar **Checklist** button converts the current line(s) into checklist items; return adds another item; return on an empty item exits.
- Each item has a hollow circle; tapping fills it with the accent colour and a checkmark. Checked text dims to secondary colour (dimming unverified; no strikethrough).
- **Reorder:** drag an item.
- **Indent:** swipe right / left on an item.
- **Sort Checked Items** setting: **Manually** or **Automatically**. Automatic moves ticked items to the bottom of their list with an animation. The first time you tick an item the app asks whether to enable sorting (**Enable Sorting** / **Don't Sort**) (unverified).
- Touch and hold a checkbox / edit menu → **Checklist** ▸ **Check All**, **Uncheck All**, **Delete Checked**, **Move Checked to Bottom** (unverified labels).

### 4.6 Tables

- Toolbar **Add Table** button inserts a **2 columns × 2 rows** table (size unverified). With text selected, it converts the selection to a table, one paragraph per cell [P].
- Tap a cell → handle buttons ("…" pills) appear above the column and beside the row [P].
  - Tap a handle → **Add Column** / **Delete Column** (or **Add Row** / **Delete Row**) [P].
  - Tap a handle to select the whole column/row (highlighted in accent yellow), then drag to reorder [P].
  - Drag the selection dot to extend a multi-cell selection [P].
- Keyboard: **Next** / return moves to the next cell; return in the last cell appends a row (unverified).
- With the cursor in a table the toolbar's table button becomes a table menu: **Copy Table**, **Share Table**, **Convert to Text**, **Delete Table** [P].
- Cell text supports bold / italic / underline / strikethrough only [P]. No merged cells, header rows, column resize, or cell background colour. Columns size evenly; wide tables scroll horizontally (unverified).

### 4.7 Collapsible sections [A]

Any **Title**, **Heading**, or **Subheading** line owns the content beneath it until the next heading of equal or higher rank. Tapping the heading reveals a chevron at its leading edge; tap to collapse (chevron points right, content hidden) or expand (chevron down). Collapsed state persists and syncs (persistence unverified). Subheadings nest inside headings.

### 4.8 Divider lines (iOS 27)

Place the cursor → open the edit (cut/copy/paste) menu → expand it → **Insert Divider Line** [A, P]. Renders as a full-width hairline; on older OS versions it shows as three dashes [P].

### 4.9 Links

- **Web link:** select text (or just place the cursor) → edit menu → **Add Link** → enter URL and optional name → Done [A]. Pasted URLs auto-link; rich previews appear for URLs pasted on their own line (unverified).
- **Note link:** in the Add Link sheet, type the target note's title and pick it; toggle **Use Note Title** or type a custom name [A]. Shortcut: type `>>` and then the note title to pick from a popup [A].
- **Section link (iOS 27):** Add Link → **Link to Section** → choose a heading; toggle **Use Section Title** or enter a custom name [A, P]. After `>>` + note, typing `/` drills into that note's sections [A, P]. Opening a section link scrolls to the section and flashes a highlight [P].
- Links that use the target's title update automatically when the target is renamed [A].
- Touch and hold a link → edit or remove [A]. Note links render in the accent colour with underline (unverified).
- **Data detectors:** addresses, emails, phone numbers, dates, units/currencies get underlined and become tappable actions [A].
- **Mentions:** `@name` in shared notes notifies that participant [A].

### 4.10 Math (Math Notes inside Notes)

- Type an expression followed by `=` and the result is filled in inline, in the accent colour [A].
- Variables: `dinner = 42` then `dinner + tip =` [P]. Unit and currency conversion work the same way [P].
- Handwritten math is supported via the drawing tools; a column of numbers with a line underneath is summed [A].
- Errors: dotted red underline for unsolvable input, dotted blue for ambiguous characters; tap for details [A].
- Graphs: an equation in x and y (y on the left) offers **Insert Graph**; further equations offer **Add to Existing Graph** [A]. Three-variable equations offer **Insert 3D Graph** [P].
- Note Actions → **Math Results** ▸ **Insert Results / Suggest Results / Off** (unverified labels; press confirms a three-way toggle).

### 4.11 Format panel ("Aa")

Opened from the **Format** button (**Aa**) in the toolbar [A]. It replaces the keyboard area as a compact sheet titled **Format** with a close (X) button (title unverified). Rows, top to bottom (layout unverified beyond the control set):

1. **Paragraph style chips** (horizontally scrollable, each rendered in its own style): **Title · Heading · Subheading · Body · Monostyled**
2. **Inline row:** **B** · *I* · U · S · highlight pen button with an adjoining colour swatch that opens the five-colour picker
3. **Structure row:** bulleted list · dashed list · numbered list | outdent · indent | block quote

Touch and hold the Aa button for a longer quick list of styles (older behaviour) [A].

### 4.12 Keyboard accessory toolbar

- Liquid Glass capsule floating just above the keyboard; **horizontally scrollable**, 18 buttons in total [P].
- First six, in order [P]: **Format (Aa)** · **Checklist** · **Table** · **Attachments (paperclip)** · **Markup / Handwriting (pen tip)** · **Writing Tools (Apple Intelligence)**.
- The remaining twelve are not enumerated by any source found; the adaptive sets below suggest they include bold, italic, underline, highlight, the list types, indent/outdent, block quote and a "more" button (unverified).
- **Adaptive:** with a plain text cursor/selection it surfaces **bold · italic · underline · highlight**; with a multi-line selection it surfaces **indent · outdent · lists · more** [P]. You can always swipe back to the full set [P].
- When typing `#` or `>>` or `@`, the bar shows suggestions instead (tags / notes / people) [A for tags].

Attachments (paperclip) menu items — see §5.1.

### 4.13 Undo / redo

Undo and Redo arrow buttons in the top bar while editing [A]; only covers changes made since the note was opened [A]. System gestures also work: three-finger swipe left/right, three-finger double-tap, shake to undo (unverified).

### 4.14 Edit (selection) menu

Horizontal bubble: **Cut · Copy · Paste · …** with an arrow that opens a vertical overflow menu [P]. Notes-specific entries: **Format** ▸ (bold/italic/underline/strikethrough), **Add Link**, **Insert Divider Line** (iOS 27), **Copy as Markdown** (iOS 27), **Writing Tools**, **New Quick Note**, plus system items (Look Up, Translate, Share, AutoFill ▸ Scan Text) [A/P for the first six; the rest unverified].

### 4.15 Find in Note

Note Actions → **Find in Note** [A]. A find bar appears above the keyboard with a text field, match count, previous/next chevrons, and Done (bar layout unverified). The magnifier menu in the bar offers options including **Include Attachments** to search inside PDFs and other attachments [A]; also Find & Replace, Match Case, Whole Words (unverified). Matches are highlighted in yellow, the current one stronger.

### 4.16 Note Actions "…" menu — full list

Top: a horizontal row of icon buttons — **Scan**, **Pin**, **Lock** (and **Delete** in some versions) [P]. Then a list (order unverified):

- **Find in Note** [A]
- **Move Note** [P]
- **Recent Notes** ▸ (quick-switch list of the last few notes) [P]
- **Lines & Grids** [A]
- **Attachment View** ▸ **Set All to Small / Set All to Large** [A]
- **Math Results** ▸ [P]
- **Delete** [A]

When the note is locked the Lock entry reads **Remove** [A].

### 4.17 Lines & Grids

Per note via Note Actions → **Lines & Grids**; default for new notes in Settings [A]. A picker with **None** plus three line spacings and three grid sizes (seven tiles) (count unverified). Paper style is mainly for handwriting and sits behind the content.

### 4.18 Writing Tools (Apple Intelligence — optional)

Proofread, Rewrite (Friendly / Professional / Concise), Summary, Key Points, List, Table [P]. Apple-only; skip or substitute.

### 4.19 Markdown

- Export a whole note: Share → **Export as Markdown** [A]. Attachments are written to an **Attachments** subfolder and referenced inline; drawings become PNGs; tables and coloured text are preserved [P].
- Import: open/share a `.md` file into Notes [P].
- iOS 27: pasting Markdown text converts to rich text; **Copy as Markdown** in the edit menu [P].
- You cannot type Markdown syntax and have it live-convert (beyond the list shortcuts) [P].

---

## 5. Attachments

### 5.1 Attachments (paperclip) menu

Items (labels confirmed [A/P]; order unverified):

1. **Attach File** (system file picker)
2. **Record Audio**
3. **Choose Photo or Video**
4. **Take Photo or Video**
5. **Scan Documents**
6. **Scan Text**

In iOS 26+ the toolbar morphs into this pop-up menu [P].

### 5.2 Photos & videos

- Picker supports multi-select; camera capture confirms with **Use Photo / Use Video** [A].
- **Save to Photos** setting optionally copies captures to the photo library [A].
- Inline display: full-width rounded image (**Large**) or a compact card with thumbnail, name and size (**Small**).
- Tap to open full screen (paged viewer across the note's attachments); touch and hold for **Copy, Share, View As ▸, Delete** (menu unverified).
- Tap a photo then the pen button to draw on it [A].
- Drag-and-drop images from other apps [A].

### 5.3 Document scanner [A]

- **Scan Documents** opens the camera with **Flash**, **Filters** (Colour / Greyscale / Black & White / Photo — names unverified), and an **Auto/Manual** shutter toggle.
- Auto mode detects page edges (yellow overlay) and captures on its own; manual mode uses the shutter, then corner-drag adjustment with **Retake / Keep Scan**.
- Scan multiple pages, then **Save**. Result is a single PDF attachment titled **Scanned Documents** (title unverified).
- Tap the thumbnail to **Adjust** (crop, filter, rotate, delete page).
- **Scan Text** uses Live Text to insert recognised text; drag to select, then **Insert**.

### 5.4 PDFs & files [A]

- Attach via drag, share sheet, or **Attach File**.
- Per-attachment menu (chevron/"…" on the attachment header): **View As ▸ Small / Medium / Large**, **Quick Look**, copy, share, rename, delete.
- Medium/Large show the pages inline: thumbnail strip toggle, pinch to zoom, swipe between pages.
- Page actions: **Rotate Left, Rotate Right, Insert Blank Page**; **Filters** and **Crop Page** for scans only.
- Annotate with the Markup tools directly on the PDF.
- Other file types appear as a card with icon, filename and size.

### 5.5 Audio recording & transcription [A]

- Paperclip → **Record Audio** → recording sheet with a large red **Record** button, live waveform and elapsed time.
- Controls: **Pause**, **Resume**, **Transcription** (speech-bubble/quote button) for a live transcript, **Done**.
- Swipe the sheet down to keep recording while typing in the note.
- The recording embeds as a card: play button, title (**New Recording** by default — unverified), date, duration.
- Tap the card for details: scrubber, transcript with the current phrase highlighted; tap any phrase to jump there.
- "…" menu: **Find in Transcript, Add Transcript to Note, Copy Transcript, Save Audio to Files, Share Audio, Delete** (last three labels unverified). Rename by tapping the title → **Save**.
- **Summary** tab is Apple Intelligence only.
- Phone/FaceTime call recordings land in Notes with transcripts (Apple-only).
- Transcription needs iPhone 12+ and a supported language.

### 5.6 Drawing / handwriting [A unless marked]

- **Handwriting Tools** button (pen tip) inserts an inline drawing canvas and shows the tool palette along the bottom; a resize handle on the canvas edge changes its height. **Done** ends drawing.
- Palette, left to right (order unverified): undo/redo · **Pen** · **Monoline (fine liner)** · **Marker (highlighter)** · **Pencil** · **Crayon** · **Fountain pen** · **Watercolour** · **Reed pen** (iOS 26, calligraphy with angle presets [P]) · **Eraser** · **Lasso** · **Ruler** · colour well · **+**.
- Tap a selected tool again → popover with five stroke widths and an opacity slider (unverified). Eraser has **Pixel Eraser / Object Eraser** modes and a size option (unverified).
- Colour: a row of swatches (black, blue, green, yellow, red) and a colour wheel opening the full picker (Grid / Spectrum / Sliders, opacity, eyedropper, saved swatches) (unverified).
- **+** menu: **Add Text, Add Signature, Add Shape** (and stickers / image description) [P].
- **Ruler:** drag with one finger, rotate with two (angle readout); strokes snap to its edge.
- **Shape recognition:** draw a shape and hold at the end to snap it to a clean shape (unverified).
- **Lasso / Smart Selection:** circle strokes, or touch-and-hold then drag, double-tap for a word, triple-tap for a sentence; then move, **Cut, Copy, Delete, Duplicate, Copy as Text, Straighten, Insert Space Above**, change colour (several labels unverified).
- Scratch out handwriting and hold to erase it; tap misspelt handwriting for corrections rendered in your own hand.
- Handwriting is OCR-indexed for search.
- **Image Wand** is Apple Intelligence only.

### 5.7 Attachment preview size [A]

- Single attachment: touch and hold (or its "…") → **View As** ▸ **Small / Large** (PDFs also **Medium**).
- Whole note: Note Actions → **Attachment View** ▸ **Set All to Small / Set All to Large**.

### 5.8 Other embedded content

Maps locations, web links (rich preview cards), and anything sent from the share sheet arrive as attachment cards [A]. Stickers and inline images inside drawing areas [A].

---

## 6. Security & sharing

### 6.1 Locking [A]

- Two methods, chosen per account in Settings → Notes → **Password**:
  - **Use Device Passcode** — device passcode + Face ID/Touch ID; nothing extra to remember.
  - **Use Custom Password** — separate password (+ hint, + optional biometrics); unrecoverable if forgotten. **Reset Password** affects only notes locked afterwards.
- Lock a note: Note Actions → **Lock** (or context menu **Lock Note**). The first use walks through choosing a method.
- Locked state: title visible in the list with a padlock; body replaced by a lock screen reading roughly **This note is locked** with a **View Note** button; padlock button in the top bar toggles lock [A for View Note].
- Unlocking one note unlocks all locked notes in that account for a few minutes. Re-lock with the open-padlock button, **Lock Now** at the top of the list, or automatically when the app backgrounds/device locks (auto case unverified).
- Remove lock: Note Actions → **Remove**.
- **Cannot be locked:** notes with video, audio, PDF or file attachments; notes with tags; Quick Notes; shared notes; notes in non-iCloud third-party accounts.
- Search shows locked notes by title only; attachments from locked notes are hidden from the attachments browser.

### 6.2 Share & collaborate [A]

- Share button → share sheet header with a mode menu under the note title: **Collaborate** (a.k.a. **Share a Link**) or **Send a Copy** (press also reports "Send Copy").
- Collaboration options: tap the summary line (**People you choose can edit**) →
  - Who can access: **People you choose** (optional **Access Requests** toggle) or **Anyone with the link**
  - Permissions: **Edit** or **View and Download Only**
  - Allow others to invite (toggle) [P]
- Folders can be shared the same way.
- In a shared note: **Collaborate** button → **Show Updates**, **Show All Activity**, **Show Highlights**, **Manage Shared Note**. Swipe right on the note body to reveal per-line author names and timestamps with colour coding.
- Manage: remove participants, cancel invitations, per-person permissions, **Sharing Options**, make someone **Co-Owner**, **Stop Sharing**.
- `@mention` notifies a participant. Orange dot in the list flags unseen changes.
- Locked notes can't be shared.

### 6.3 Send a Copy / export / print [A]

Share sheet actions for a note:
- **Send a Copy** — sends a static copy via any share target (text + attachments).
- **Markup** — renders the note to PDF, lets you annotate, then save/share. This is the "export as PDF" path. Multi-page PDF attachments contribute only their first page.
- **Export as Markdown** — see §4.19.
- **Print** — standard print sheet; pinch the preview to get a PDF (unverified).
- **Open in Pages** — hands the note to Pages.
- Also typically present: **Copy**, **Save to Files**, **Find in Note**, **Move Note** (unverified).

---

## 7. System integration

### 7.1 Quick Note [A]

- Control Center **Quick Note** control opens a small floating note sheet over any app; **Save** when done.
- Share sheet → **Add to Quick Note** (press also notes a **New Quick Note** item in the text-selection menu).
- Captures app links; revisiting a linked page in Safari surfaces a Quick Note thumbnail.
- Stored in the **Quick Notes** folder.

### 7.2 Widgets

| Widget | Sizes | Contents |
|---|---|---|
| **Folder** | Small · Medium · Large · **Extra Large** (iOS 27) | Folder name header + most recent notes: 1 / 3 / up to 6 [P]; XL shows more [P]. Rows = title, date, snippet, thumbnail. Tap a row to open that note. |
| **Note** | Small (medium/large unverified) | A single chosen note: title + beginning of the body [P] |
| **Quick Note** | Extra Large (iOS 27) [P]; smaller sizes (unverified) | Recent Quick Notes plus a compose shortcut (contents unverified) |

Widget configuration: choose the folder/note via **Edit Widget**. Widgets use the note-paper look: white (light) or near-black (dark) with yellow header text (unverified).

Lock Screen: a Notes control can replace the Flashlight/Camera buttons [P]; Lock Screen widget/Control Center controls for **Notes** and **Quick Note** [A/P].

### 7.3 Lock Screen access [A]

Setting **Access Notes from Lock Screen**: **Off**, **Always Create New Note**, **Resume Last Note**. Resume has sub-options for which note to resume and after how long a passcode is required (sub-options unverified). Notes opened this way allow writing without unlocking; other notes remain hidden.

### 7.4 Share-sheet "save to Notes" [A]

From any app: Share → **Notes** → a compose sheet showing the shared item, an optional text field, and a destination picker (**New Note** or an existing note) → **Save**. Also **Add to Quick Note**.

### 7.5 Home Screen quick actions (touch and hold the app icon)

**New Note · New Checklist · New Photo · Scan Document** (unverified; an audio-recording entry may also exist).

### 7.6 Siri, Shortcuts, Spotlight

- Classic Siri: create a note by dictation, append to a note, open or search notes (unverified details).
- Siri AI (iOS 27; Apple-only): generates note content, offers **Add to Notes** on some messages [P]; as of iOS 27.3 can create/update/delete notes, folders and tags, lock/unlock, add links and tags, scan, start/stop recordings, format text and tick checklist items [P].
- Shortcuts actions (names partly unverified): **Create Note**, **Append to Note**, **Find Notes**, **Show Note**, **Show Notes Folder**, plus folder/tag management. Create and Append have an **Interpret as Markdown** toggle in iOS 27 [P].
- Spotlight indexes note titles/content (toggle under Search in settings) [A].
- Handoff/Continuity, Apple Watch app (view, create, dictate) [P] — Apple-only.

### 7.7 Settings → Apps → Notes — every setting

Top-level items are Apple-confirmed [A]; values and the contents of **Viewing** are filled from older documentation and marked where unverified.

| Setting | Values / notes |
|---|---|
| **Siri** | Learn from this app, suggestions toggles [A] |
| **Search** | Show app/content in Search and widgets [A] |
| **Notifications** | Standard notification settings (listed in the iOS 18 guide; not in the iOS 27 list) |
| **Language** | Only if several system languages are installed [A] |
| **Notes Accounts** | Add / remove accounts [A] |
| **Default Account** | Which account Siri and the widget write to [A] |
| **Password** | Per account: **Use Device Passcode** / **Use Custom Password**, Face ID toggle, **Reset Password** [A] |
| **"On My iPhone" Account** | Toggle for a local-only account [A] |
| **Mention Notifications** | Toggle [A] |
| **Viewing** ▸ **Sort Notes By** | Date Edited (default) · Date Created · Title [A/P] |
| **Viewing** ▸ **Group Notes By Date** | Toggle, default on [A] |
| **Viewing** ▸ **New Notes Start With** | Title (default) · Heading · Subheading · Body [P] |
| **Viewing** ▸ **Sort Checked Items** | Manually · Automatically [A] |
| **Viewing** ▸ **Lines & Grids** | None + line styles + grid styles [A] |
| **Viewing** ▸ **Note Backgrounds** | Dark · Light — lets notes stay on white paper while the system is in Dark Mode (unverified for iOS 27) |
| **App Links** | Toggle: suggest app links in Quick Notes [A] |
| **Auto Convert to Tag** | Toggle, default on [A] |
| **Math Results** | Insert Results · Suggest Results · Off (unverified as a Settings entry; exists in the note menu) |
| **Save to Photos** | Toggle, default off [A] |
| **Access Notes from Lock Screen** | Off · Always Create New Note · Resume Last Note [A] |
| **Resume Quick Notes** (naming unverified) | Whether a new Quick Note reopens the last one (unverified) |

Recommended extra settings for an Android clone (not in Apple's list): theme (System/Light/Dark), accent colour, backup/export location, biometric lock method, default folder.

---

## 8. Visual design spec

### 8.1 Colour

Apple's HIG (updated for iOS 26) lists these system values [A]. Hex computed from the published RGB.

| Token | Light | Dark | Use in Notes |
|---|---|---|---|
| **System Yellow** (Notes accent) | `#FFCC00` | `#FFD600` | Tint for buttons, links, tags, checkmarks, selection handles, Done button fill |
| Yellow, increased contrast | `#A16A00` | `#FEDF43` | Accessibility variant |
| **System Orange** (suggested Orange Notes accent) | `#FF8D28` | `#FF9230` | Apple uses it for the pin swipe and the unread dot |
| Orange, increased contrast | `#C55300` | `#FFA056` | |
| System Red | `#FF383C` | `#FF4245` | Delete, record button |
| System Blue | `#0088FF` | `#0091FF` | Share swipe, blue highlight |
| System Purple | `#CB30E0` | `#DB34F2` | Move swipe, purple highlight |
| System Pink | `#FF2D55` | `#FF375F` | Pink highlight |
| System Mint | `#00C8B3` | `#00DAC3` | Mint highlight |
| System Green | `#34C759` | `#30D158` | |
| Gray | `#8E8E93` | `#8E8E93` | Secondary icons |
| Gray 2 | `#AEAEB2` | `#636366` | |
| Gray 3 | `#C7C7CC` | `#48484A` | Chevrons, separators |
| Gray 4 | `#D1D1D6` | `#3A3A3C` | |
| Gray 5 | `#E5E5EA` | `#2C2C2E` | Search-field fill |
| Gray 6 | `#F2F2F7` | `#1C1C1E` | Grouped background (light) / card (dark) |

Notes on the accent: before iOS 26 system yellow in dark mode was `#FFD60A`. Text-weight yellow on a white background reads poorly; the pre-glass Notes app drew text buttons in a deeper gold (roughly `#E0A000`–`#DFA800`) (unverified). For Orange Notes, use one orange accent everywhere Apple uses yellow and keep the white-on-accent checkmark for the Done button.

Surfaces (standard iOS semantic colours; values well known but not re-fetched — treat as (unverified) except Gray 6):

| Surface | Light | Dark |
|---|---|---|
| Folders / notes-list background (grouped) | `#F2F2F7` | `#000000` |
| List row / card | `#FFFFFF` | `#1C1C1E` |
| Note editor paper | `#FFFFFF` | `#000000` (or `#1C1C1E` elevated) |
| Primary text | `#000000` | `#FFFFFF` |
| Secondary text (date, snippet) | `#3C3C43` @ 60% | `#EBEBF5` @ 60% |
| Tertiary text / placeholder | `#3C3C43` @ 30% | `#EBEBF5` @ 30% |
| Separator | `#3C3C43` @ 29% | `#545458` @ 60% |
| Text selection | accent @ ~20–30% | accent @ ~30% |

Highlight colours render as the hue at low opacity (~20–25%) behind text that is tinted with the full hue (opacity unverified).

### 8.2 Typography

System font: SF Pro (use Inter or Roboto Flex / Google Sans on Android). Standard iOS Dynamic Type sizes at the default "Large" setting: Large Title 34, Title 1 28, Title 2 22, Title 3 20, Headline 17 semibold, Body 17, Callout 16, Subheadline 15, Footnote 13, Caption 12. All text scales with the system text-size setting.

Editor paragraph styles — best estimate, **all (unverified)**; calibrate against device screenshots:

| Style | Size (pt → use sp) | Weight | Notes |
|---|---|---|---|
| Title | 28 | Bold | ~34 line height |
| Heading | 22 | Bold | |
| Subheading | 20 | Semibold | |
| Body | 17 | Regular | ~22 line height; iOS 26 slightly loosened spacing [P] |
| Monostyled | 16–17 | Regular, monospaced (SF Mono → JetBrains Mono / Roboto Mono) | no ligatures |
| Block quote | 17 | Regular, secondary colour | 3–4 pt leading bar, ~16 pt inset |
| List items | 17 | Regular | ~24–28 pt indent per level; bullet cycles •, ◦, ▪ by depth |
| Checklist | 17 | Regular | 22 pt circle, 1.5 pt stroke; filled accent + white tick when done |

List UI:

| Element | Size | Weight |
|---|---|---|
| Large title ("Folders", folder name) | 34 | Bold |
| Collapsed nav title | 17 | Semibold |
| Account / date section header | 20–22 | Bold |
| Note row title | 17 | Semibold |
| Note row date + snippet | 15 | Regular, secondary |
| Note row folder line | 13–15 | Regular, secondary |
| Folder row name / count | 17 / 17 secondary | Regular |
| Note count footer | 11–13 | Regular |
| Editor timestamp | 13 | Regular, secondary, centred |

### 8.3 Shape & metrics (unverified unless marked)

- Inset grouped list: 16 pt horizontal margin; card corner radius ~10–12 pt pre-glass, ~20–26 pt in iOS 26+ (more rounded, concentric with the display corners).
- Row height: folder rows ~44–52 pt; note rows ~64–76 pt (two/three lines); separators inset to the text edge.
- Note row thumbnail: ~40–48 pt square, radius ~6–8 pt.
- Gallery tile: portrait card, radius ~10–12 pt, hairline border + soft shadow; title 13–15 pt semibold centred below, date in secondary.
- Tag chip: capsule, ~32 pt tall, 12–14 pt horizontal padding, Gray 5 fill; selected = accent fill.
- Glass buttons: 44 pt circles (single icon) or capsules (grouped icons with ~8 pt spacing) [P for circle/pill shapes].
- Bottom search pill: ~44–48 pt tall capsule, full width minus margins and the compose button; compose button is a separate 44–48 pt glass circle to its right.
- Inline image attachment: full content width, radius ~8–12 pt. Small attachment card: ~64–72 pt tall, radius ~10–12 pt, Gray 6 fill.
- Table: 1 pt Gray 3 borders, outer radius ~6 pt, cell padding ~8 pt.
- Menus: large radius (~20+ pt), icons on the leading edge [P].

### 8.4 Liquid Glass behaviour (iOS 26+)

Confirmed points [A HIG / P]:
- Controls float above content in a separate glass layer; there are no opaque nav or tool bars. Glass has no colour of its own and picks up what scrolls beneath it, flipping its icons dark/light for contrast.
- Buttons are circles or capsules; related buttons group inside one capsule. On press they scale up slightly and brighten.
- Only the primary action gets a tinted (accent-filled) glass background — in Notes, the **Done** checkmark. Everything else is clear glass with monochrome glyphs. Text buttons are mostly replaced by symbols (checkmark for Done, X for close).
- Scroll edge effect: content blurs and fades as it passes under the top and bottom controls instead of meeting a hard bar line.
- Search sits at the bottom on iPhone, always visible on Folders and the notes list.
- The editor toolbar is a compact, rounded, swipeable glass capsule above the keyboard; the keyboard itself has rounded corners.
- Menus are larger and rounder, grow out of the button that opened them, and return into it on dismissal (morph behaviour unverified in press, standard in the design system).
- Half-height sheets are inset from the screen edges with large corner radii and become opaque when expanded.
- Large title collapses into the centre of the top bar while scrolling.

Android implementation guidance: approximate glass with a blurred, slightly translucent surface (RenderEffect blur on Android 12+, haze-style libraries for Compose), a 1 px light inner stroke, a soft shadow, and luminance-adaptive icon colour. Provide a solid-surface fallback for older devices and for reduced-transparency accessibility.

### 8.5 Compose button & search placement (current iOS)

- **Search:** bottom of the screen, glass capsule with magnifier, placeholder **Search**, and a microphone on the right [P].
- **Compose (New Note):** separate glass circle at the bottom-right, next to the search capsule; present on Folders, the notes list, and inside a note [P]. Tapping it pushes a new empty note with the keyboard up.
- Inside a note the same bottom slot is taken by the formatting toolbar (left) with the compose button still on the right [P].

### 8.6 Animations worth replicating

- Push/pop navigation with interactive back-swipe; large title ↔ inline title transition.
- New note: editor slides in and the keyboard rises together.
- Checklist tick: circle fills with accent, tick draws; with auto-sort, the row glides to the bottom after a short delay.
- Section collapse/expand: chevron rotates 90°, content height animates.
- Swipe actions revealing with rubber-banding and a full-swipe commit.
- Context menu: row lifts into a rounded preview with the background dimmed, menu springs out.
- Glass button press: slight scale-up and highlight; menus morph out of their source button.
- Toolbar morphing between default tools, adaptive formatting tools and suggestion chips.
- Search capsule expanding to full width with the keyboard.
- Pin: row slides up into the Pinned section. Delete: row collapses.
- Drag to reorder checklist items, table rows/columns and folders with a lifted shadow.
- Gallery ↔ list cross-fade.
- Math result fading in after `=` in the accent colour.
- Lock/unlock: padlock glyph opens/closes; content cross-fades.
- Audio recording waveform; transcript phrase highlight following playback.
- Haptics: light tap on tick, pin, swipe commit, and drag pickup.

---

## 9. Prioritised implementation checklist

Priority: **P0** = core clone experience, **P1** = expected by regular users, **P2** = advanced/nice to have.
"Cloud/Apple-only?" = **yes** when the feature needs a sync backend or an Apple-proprietary service to be faithful; **no** when it can be fully local on Android.

| Feature | Details needed to implement | Priority | Needs cloud/Apple-only? |
|---|---|---|---|
| Folders screen | Inset grouped list, account sections, counts, large title, bottom search + compose | P0 | no |
| Default folders | Notes (permanent), All Notes aggregate, Recently Deleted (hidden when empty) | P0 | no |
| Create / rename / delete folder | New Folder sheet, context menu, swipe-left delete, contents to trash | P0 | no |
| Nested folders | Drag onto folder, expand/collapse chevron, Move This Folder picker | P1 | no |
| Reorder folders (Edit mode) | Drag handles, per-folder "…" menu | P2 | no |
| Notes list — list view | Title, date + snippet, folder line, thumbnail, lock/shared glyphs | P0 | no |
| Notes list — gallery view | Thumbnail grid, title/date below, toggle in Folder Actions | P1 | no |
| Sort options | Date Edited / Date Created / Title + direction; per-folder override and global default | P0 | no |
| Group by date | Pinned, Today, Yesterday, Previous 7 Days, Previous 30 Days, months, years | P0 | no |
| Pin notes | Right-swipe, context menu, collapsible Pinned section | P0 | no |
| Swipe actions | Right: pin; left: share, move, delete; full-swipe commit | P0 | no |
| Note context menu | Pin, Lock, Share, Send a Copy, Move, Delete + preview | P1 | no |
| Note count | "N Notes" label | P0 | no |
| Multi-select | Select Notes mode; Move / Tags / Delete; Move All / Delete All | P1 | no |
| Move note | Folder picker sheet with new-folder option | P0 | no |
| Recently Deleted | 30-day retention job, recover (Move), permanent delete confirm, read-only view | P0 | no |
| Search (global) | Bottom search bar, Top Hits, match highlighting, folder label; full-text index (FTS) | P0 | no |
| Search suggestions | Filter tokens: Shared, Locked, Checklists, Tags, Drawings, Scans, Attachments | P1 | no |
| Search inside images/handwriting | OCR + image labelling (ML Kit) feeding the index | P2 | no |
| Find in Note | Find bar, match count, prev/next, Include Attachments | P1 | no |
| Title from first line | First paragraph = title; New Notes Start With setting | P0 | no |
| Paragraph styles | Title, Heading, Subheading, Body, Monostyled | P0 | no |
| Lists | Bulleted, dashed, numbered; auto-continue, auto-exit, markdown-style triggers | P0 | no |
| Block quote | Leading bar + inset paragraph style | P1 | no |
| Inline styles | Bold, italic, underline, strikethrough | P0 | no |
| Highlight colours | Purple, pink, orange, mint, blue (text tint + soft background) | P1 | no |
| Indent / outdent | Buttons + swipe on list items; multi-level bullets | P0 | no |
| Checklists | Toggle, reorder by drag, swipe to indent, auto-sort checked to bottom, bulk check/uncheck/delete checked | P0 | no |
| Tables | Insert 2×2, add/delete/reorder rows & columns via handles, cell navigation, Copy/Share/Convert to Text/Delete Table | P1 | no |
| Collapsible sections | Chevron on Title/Heading/Subheading; persisted collapsed state; nesting rules | P1 | no |
| Divider line | Insert Divider Line from edit menu; hairline block | P2 | no |
| Web links | Add Link sheet (URL + name), auto-link pasted URLs, edit/remove on long-press | P1 | no |
| Note-to-note links | `>>` trigger with title autocomplete; Use Note Title; auto-rename | P1 | no |
| Section links | Link to Section, `/` drill-down, scroll-to + flash highlight | P2 | no |
| Data detectors | Phone, email, address, date → Android intents | P2 | no |
| Tags | `#tag` activation on space, accent colour, autocomplete bar, Auto Convert setting | P1 | no |
| Tag browser | Chips under folders; All Tags; multi-select include/exclude; any/all; rename/delete | P1 | no |
| Smart Folders | Filter builder with the 11 filters, any/all matching, convert folder, edit | P2 | no |
| Math — typed inline | Evaluate on `=`, variables, units; Insert/Suggest/Off setting | P2 | no |
| Math — graphs, handwriting | Insert Graph, 3D graph, handwritten math recognition | P2 | yes |
| Format (Aa) panel | Style chips row, B/I/U/S + highlight row, lists + indent + quote row | P0 | no |
| Keyboard toolbar | Floating scrollable capsule: Aa, checklist, table, attach, draw, (AI); adaptive sets | P0 | no |
| Undo / redo | Top-bar arrows; per-session history | P0 | no |
| Edit menu additions | Format, Add Link, Insert Divider Line, Copy as Markdown | P1 | no |
| Note Actions menu | Scan/Pin/Lock row; Find in Note, Move Note, Recent Notes, Lines & Grids, Attachment View, Math Results, Delete | P0 | no |
| Recent Notes | Quick-switch submenu of last-opened notes | P2 | no |
| Lines & Grids | Per-note paper style + default setting | P2 | no |
| Photos & videos | Photo Picker, camera capture, inline display, full-screen viewer, Save to Photos | P0 | no |
| Document scanner | Edge detection, auto/manual capture, filters, multi-page → PDF (ML Kit Document Scanner) | P1 | no |
| Scan Text | Live OCR insert (ML Kit Text Recognition) | P2 | no |
| File attachments | SAF picker, card with icon/name/size, open with intent | P1 | no |
| PDF inline viewing | Small/Medium/Large, page thumbnails, rotate, insert blank page, annotate | P2 | no |
| Audio recording | Record/pause/resume, waveform, inline player card, rename, save/share/delete | P1 | no |
| Audio transcription | Live + post transcript, tap-to-seek, Find in Transcript, Add Transcript to Note (on-device speech recognition) | P2 | no |
| AI summary of recordings | Summary tab | P2 | yes |
| Call recording to notes | Phone/FaceTime integration | P2 | yes |
| Drawing canvas | Inline resizable canvas; pen, marker, pencil, eraser (pixel/object), lasso, ruler; widths, opacity, colour picker; undo | P1 | no |
| Extra drawing tools | Monoline, crayon, fountain pen, watercolour, reed pen; shapes, text, signature | P2 | no |
| Handwriting recognition | Search, title suggestion, Copy as Text, Straighten | P2 | no |
| Attachment size | View As Small/Large (PDF Medium); Set All to Small/Large | P1 | no |
| Attachments browser | View Attachments grid by type; Show in Note | P1 | no |
| Lock notes | Device credential/biometric (BiometricPrompt) or custom password; encrypted at rest; Lock Now; grouped unlock timeout; lock restrictions | P1 | no |
| Send a Copy | Android share sheet with text/HTML + attachments | P0 | no |
| Export as Markdown | .md + Attachments folder; tables, colours, drawings as PNG | P1 | no |
| Markdown import / paste | Open .md into a note; paste Markdown → rich text; Copy as Markdown | P2 | no |
| Export as PDF / Print | Render note to PDF; Android print framework | P1 | no |
| Collaboration | Share link, permissions, live co-editing, activity view, highlights, mentions, unread dot | P2 | yes |
| Shared folder / Shared system folder | Folder-level sharing, Manage Shared Folder | P2 | yes |
| Multiple accounts & sync | Cloud sync, "On device" local account, default account | P1 | yes |
| Quick Note | Quick Settings tile / floating bubble; share-sheet "Add to Quick Note"; Quick Notes folder | P1 | no |
| Share-sheet "save to Notes" | Share target: new note or append to existing | P0 | no |
| Home-screen widgets | Folder widget (S/M/L/XL), single-note widget, Quick Note widget (Glance) | P1 | no |
| App-icon shortcuts | New Note, New Checklist, New Photo, Scan Document | P1 | no |
| Lock-screen access | Create/resume note from lock screen (limited on Android; lock-screen shortcut/tile) | P2 | no |
| Assistant / Shortcuts | App Actions / intents for create, append, search | P2 | no |
| Siri AI / Writing Tools / Image Wand / Image Playground | Generative features | P2 | yes |
| Apple Watch / Handoff / Pages export | Ecosystem hand-offs | P2 | yes |
| Settings screen | Sort Notes By, Group Notes By Date, New Notes Start With, Sort Checked Items, Lines & Grids, Note Backgrounds, Auto Convert to Tag, Save to Photos, Password, Default Account, Lock Screen access, Math Results | P0 | no |
| Light / dark themes | Semantic colour set from §8.1; optional light note paper in dark mode | P0 | no |
| Liquid Glass chrome | Floating blurred capsules/circles, tinted Done button, scroll-edge fade, bottom search + compose | P1 | no |
| Motion & haptics | Items in §8.6 | P1 | no |
| Dynamic text scaling | All text in sp; respect system font scale | P0 | no |
| Accessibility | TalkBack labels, contrast variants of the accent, reduce-transparency fallback | P1 | no |

---

## Open items to verify on a real iPhone running iOS 27

1. Exact position of the New Folder button and the note count in the iOS 26+ layout.
2. Order of items in the Folder Actions, Note Actions, context and paperclip menus.
3. The twelve toolbar buttons after the first six, and the Format panel's exact row layout.
4. Swipe-action colours and whether they are full-height slabs or glass circles.
5. Editor font sizes/weights and list/card corner radii.
6. Full search-suggestion list and results section names.
7. Contents of Settings → Notes → Viewing in iOS 27 (Note Backgrounds, Math Results).
8. Default table size and table keyboard behaviour.
9. Whether "Previous 7 Days" is still a date-group header.

## Sources

Apple
- iPhone User Guide (iOS 27), Notes chapters: https://support.apple.com/guide/iphone/get-started-with-notes-iph9e04f3be2/ios (and the 20 sibling pages: create-and-format-notes, use-quick-notes, add-drawings-and-handwriting, enter-formulas-and-equations, add-photos-video-and-more, record-and-transcribe-audio, scan-text-and-documents, work-with-pdfs, add-links, search-notes, organize-in-folders, organize-with-tags, use-smart-folders, share-and-collaborate, export-or-print-notes, lock-notes, delete-and-recover-notes, add-or-remove-accounts, change-the-notes-view, change-notes-settings)
- Use Tags and Smart Folders in Notes: https://support.apple.com/en-ae/102288
- Create a checklist with Notes: https://support.apple.com/en-gb/102296
- Use Notes on your iPhone, iPad: https://support.apple.com/en-az/118442
- Human Interface Guidelines — Color: https://developer.apple.com/design/human-interface-guidelines/color

Press
- MacRumors, iOS 27 Notes features: https://macrumors.com/2026/06/17/ios-27-apple-notes-app-new-features
- 9to5Mac, everything new for Notes in iOS 27: https://9to5mac.com/2026/09/28/heres-everything-new-for-apple-notes-in-ios-27/
- 9to5Mac, section links: https://9to5mac.com/2026/06/25/apple-notes-adds-a-power-user-feature-in-ios-27-thats-rare-in-other-apps/
- 9to5Mac, iOS 27.3 Siri controls for Notes: https://9to5mac.com/2026/12/15/apple-notes-adds-a-powerful-new-advantag
- 9to5Mac, iOS 27 extra-large widgets: https://9to5mac.com/2026/10/14/ios-27-adds-brand-new-widgets-for-your-iphones-home-screen/
- MacStories iOS 27 review (Notes page): https://www.macstories.net/stories/ios-and-ipados-27-review/11/
- MacRumors, iOS 26 Notes guide: https://www.macrumors.com/guide/ios-26-notes-app-reminders-app/
- 9to5Mac, everything new for Notes in iOS 26: https://9to5mac.com/2025/10/16/heres-everything-new-for-apple-notes-in-ios-26/
- 9to5Mac, iOS 26 adaptive toolbar: https://9to5mac.com/2025/10/10/ios-26s-notes-app-adds-a-clever-new-way-to-use-its-many-tools/
- MacStories iOS 26 review (buttons, toolbars): https://www.macstories.net/stories/ios-and-ipados-26-the-macstories-review/3
- Geeky Gadgets, iOS 26 Notes guide: https://www.geeky-gadgets.com/apple-notes-ios-26-new-features-guide/
- MacRumors, iOS 18 Notes guide: https://www.macrumors.com/guide/ios-18-notes-app
- MacRumors, iOS 18 highlight colours: https://www.macrumors.com/2024/06/11/ios-18-notes-app-colors/
- MacRumors, iOS 16 Notes guide: https://www.macrumors.com/guide/notes-reminders-ios-16
- Gadget Hacks, iOS 16 Notes: https://ios.gadgethacks.com/how-to/apple-notes-has-13-new-features-upgrades-ios-16-you-should-know-about-0385084
- Gadget Hacks, iOS 14 Notes: https://ios.gadgethacks.com/how-to/12-new-notes-features-ios-14-improve-navigation-drawing-folders-more-0342084
- iGeeksBlog, tables in Notes: https://www.igeeksblog.com/how-to-use-tables-in-notes-app-on-iphone-mac/
- iMore, customising Notes settings: https://imore.com/how-customize-notes-app-iphone-and-ipad
