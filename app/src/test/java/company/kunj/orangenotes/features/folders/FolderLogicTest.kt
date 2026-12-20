package company.kunj.orangenotes.features.folders

import company.kunj.orangenotes.core.data.ChecklistFilter
import company.kunj.orangenotes.core.data.DateFilterMode
import company.kunj.orangenotes.core.data.FolderEntity
import company.kunj.orangenotes.core.data.FolderNode
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.SmartFilter
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.data.TagMatch
import company.kunj.orangenotes.core.data.TriState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderLogicTest {
    private fun node(id: String, depth: Int, children: Boolean = false, smart: Boolean = false, parent: String? = null) =
        FolderNode(FolderEntity(id, id.replaceFirstChar { it.uppercase() }, parent, smartFilterJson = if (smart) "{}" else null, createdAt = 0, updatedAt = 0), depth, 0, children)

    // notes, quick, work > (a > (deep), b), smart, home
    private val tree = listOf(
        node(SystemFolders.NOTES, 0), node(SystemFolders.QUICK_NOTES, 0),
        node("work", 0, children = true), node("a", 1, children = true, parent = "work"), node("deep", 2, parent = "a"), node("b", 1, parent = "work"),
        node("smart", 0, smart = true), node("home", 0),
    )
    private fun ids(l: List<FolderNode>) = l.map { it.folder.id }

    @Test fun collapsedParentsHideTheirWholeSubtree() {
        assertEquals(ids(tree), ids(FolderLogic.visible(tree, emptyList())))
        assertEquals(listOf(SystemFolders.NOTES, SystemFolders.QUICK_NOTES, "work", "smart", "home"), ids(FolderLogic.visible(tree, listOf("work"))))
        assertEquals(listOf(SystemFolders.NOTES, SystemFolders.QUICK_NOTES, "work", "a", "b", "smart", "home"), ids(FolderLogic.visible(tree, listOf("a"))))
        assertEquals(ids(tree), ids(FolderLogic.visible(tree, listOf("home", "gone"))))
        assertEquals(listOf("x"), FolderLogic.toggleCollapsed(emptyList(), "x")); assertEquals(emptyList<String>(), FolderLogic.toggleCollapsed(listOf("x"), "x"))
    }

    @Test fun descendantsAndMoveTargets() {
        assertEquals(setOf("a", "deep", "b"), FolderLogic.descendants(tree, "work"))
        assertEquals(setOf("deep"), FolderLogic.descendants(tree, "a"))
        assertTrue(FolderLogic.descendants(tree, "home").isEmpty())
        assertEquals(listOf(SystemFolders.NOTES, "home"), ids(FolderLogic.folderTargets(tree, "work")))
        assertEquals(listOf(SystemFolders.NOTES, "work", "b", "home"), ids(FolderLogic.folderTargets(tree, "a")))
        assertFalse("smart" in ids(FolderLogic.noteTargets(tree))); assertTrue(SystemFolders.QUICK_NOTES in ids(FolderLogic.noteTargets(tree)))
    }

    @Test fun reorderMovesToTheTargetSlot() {
        val l = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), FolderLogic.reorder(l, "a", "c"))
        assertEquals(listOf("d", "a", "b", "c"), FolderLogic.reorder(l, "d", "a"))
        assertEquals(l, FolderLogic.reorder(l, "a", "zzz")); assertEquals(l, FolderLogic.reorder(l, "b", "b"))
    }

    @Test fun convertToSmartRules() {
        assertEquals("Trip-Plans_2026", FolderLogic.tagNameFor("  Trip  Plans_2026! "))
        assertEquals("folder", FolderLogic.tagNameFor("!!!"))
        val locked = NoteSummary("n", "home", "t", "", 0, 0, false, true, null, "", "", 0, 0, false, null)
        assertNull(FolderLogic.convertBlocker(tree.last(), emptyList()))
        assertNotNull(FolderLogic.convertBlocker(tree.last(), listOf(locked)))
        assertNotNull(FolderLogic.convertBlocker(tree[2], emptyList()))
        assertNotNull(FolderLogic.convertBlocker(tree[0], emptyList()))
        assertNotNull(FolderLogic.convertBlocker(tree[6], emptyList()))
    }

    @Test fun retagSmartFilters() {
        val f = SmartFilter(tags = listOf("Work", "ideas"))
        assertEquals(listOf("job", "ideas"), FolderLogic.retagFilter(f, "work", "job")!!.tags)
        assertEquals(listOf("ideas"), FolderLogic.retagFilter(f, "WORK", null)!!.tags)
        assertEquals(listOf("ideas"), FolderLogic.retagFilter(f, "work", "Ideas")!!.tags.map { it.lowercase() })
        assertNull(FolderLogic.retagFilter(f, "other", "x"))
    }

    // ----- Smart Folder editor state -----

    @Test fun newEditorIsInvalidUntilNamedAndFiltered() {
        var s = SmartFilterEditorState.forNew()
        assertFalse(s.isValid); assertTrue(s.enabledFields.isEmpty()); assertEquals(SmartField.entries.toList(), s.availableFields)
        s = s.withName("Todo")
        assertFalse(s.isValid)
        s = s.enable(SmartField.CHECKLISTS)
        assertTrue(s.isValid); assertEquals(ChecklistFilter.ANY, s.result().checklists); assertEquals("Any", s.valueLabel(SmartField.CHECKLISTS))
        assertFalse(s.withName("  ").isValid)
    }

    @Test fun tagsAndFoldersStayPendingUntilSomethingIsPicked() {
        var s = SmartFilterEditorState.forNew("x").enable(SmartField.TAGS)
        assertTrue(s.isEnabled(SmartField.TAGS)); assertFalse(s.isActive(SmartField.TAGS)); assertFalse(s.isValid)
        assertEquals("Select Tags", s.valueLabel(SmartField.TAGS))
        s = s.toggleTag("work")
        assertTrue(s.isValid); assertEquals("Any Selected Tag", s.valueLabel(SmartField.TAGS))
        s = s.toggleTag("ideas").withTagMatch(TagMatch.ALL)
        assertEquals(listOf("work", "ideas"), s.result().tags); assertEquals("All Selected Tags", s.valueLabel(SmartField.TAGS))
        s = s.toggleTag("WORK").toggleTag("ideas")
        assertTrue(s.isEnabled(SmartField.TAGS)); assertFalse(s.isValid)
        s = s.disable(SmartField.TAGS)
        assertFalse(s.isEnabled(SmartField.TAGS))

        s = s.enable(SmartField.FOLDERS).toggleFolder("f1")
        assertEquals("Work", s.valueLabel(SmartField.FOLDERS, mapOf("f1" to "Work")))
        assertEquals("2 Folders", s.toggleFolder("f2").valueLabel(SmartField.FOLDERS))
        assertEquals(emptyList<String>(), s.toggleFolder("f1").result().folderIds)
    }

    @Test fun everySmartFilterFieldCanBeEnabledEditedAndDisabled() {
        var s = SmartFilterEditorState.forNew("All")
        SmartField.entries.forEach { s = s.enable(it) }
        s = s.toggleTag("t").toggleFolder("f")
        assertEquals(SmartField.entries.toList(), s.enabledFields); assertTrue(s.availableFields.isEmpty())
        s = s.withCreated(DateFilterMode.LAST_7_DAYS).withEdited(DateFilterMode.LAST_12_MONTHS).withChecklists(ChecklistFilter.UNCHECKED)
            .withTri(SmartField.QUICK_NOTES, TriState.EXCLUDE).withTri(SmartField.PINNED, TriState.INCLUDE).withTri(SmartField.LOCKED, TriState.EXCLUDE).withMatchAll(false)
        val f = s.result()
        assertEquals(DateFilterMode.LAST_7_DAYS, f.created); assertEquals(DateFilterMode.LAST_12_MONTHS, f.edited); assertEquals(ChecklistFilter.UNCHECKED, f.checklists)
        assertEquals(TriState.EXCLUDE, f.quickNotes); assertEquals(TriState.INCLUDE, f.pinned); assertEquals(TriState.EXCLUDE, f.locked); assertFalse(f.matchAll)
        assertEquals("Last 7 Days", s.valueLabel(SmartField.DATE_CREATED)); assertEquals("Last 12 Months", s.valueLabel(SmartField.DATE_EDITED))
        assertEquals("Unchecked", s.valueLabel(SmartField.CHECKLISTS)); assertEquals("Exclude", s.valueLabel(SmartField.LOCKED)); assertEquals("Include", s.valueLabel(SmartField.PINNED))
        SmartField.entries.forEach { s = s.disable(it) }
        assertEquals(SmartFilter(matchAll = false), s.result()); assertFalse(s.isValid)
    }

    @Test fun attachmentOptionsCombineAndFallBackToAny() {
        var s = SmartFilterEditorState.forNew("x").enable(SmartField.ATTACHMENTS)
        assertEquals(listOf("ANY"), s.result().attachmentKinds); assertEquals("Any", s.valueLabel(SmartField.ATTACHMENTS))
        s = s.toggleAttachment(AttachmentOption.PHOTOS_VIDEOS).toggleAttachment(AttachmentOption.SCANS)
        assertEquals(listOf("IMAGE", "VIDEO", "SCAN"), s.result().attachmentKinds); assertEquals("Photos & Videos, Scans", s.valueLabel(SmartField.ATTACHMENTS))
        assertFalse(s.hasAttachmentOption(AttachmentOption.ANY)); assertTrue(s.hasAttachmentOption(AttachmentOption.SCANS))
        s = s.toggleAttachment(AttachmentOption.PHOTOS_VIDEOS).toggleAttachment(AttachmentOption.SCANS)
        assertEquals(listOf("ANY"), s.result().attachmentKinds)
        assertEquals(listOf("ANY"), s.toggleAttachment(AttachmentOption.AUDIO).toggleAttachment(AttachmentOption.ANY).result().attachmentKinds)
    }

    @Test fun existingFilterRoundTripsAndTagPrefillWorks() {
        val f = SmartFilter(tags = listOf("a"), pinned = TriState.INCLUDE)
        val s = SmartFilterEditorState.forExisting("Mine", f)
        assertEquals(listOf(SmartField.TAGS, SmartField.PINNED), s.enabledFields); assertTrue(s.isValid); assertEquals(f, s.result())
        val fromTag = SmartFilterEditorState.forNew("#work", listOf("work"))
        assertTrue(fromTag.isValid); assertEquals(listOf("work"), fromTag.result().tags)
    }
}
