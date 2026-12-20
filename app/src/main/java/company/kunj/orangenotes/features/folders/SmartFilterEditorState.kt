package company.kunj.orangenotes.features.folders

import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.ChecklistFilter
import company.kunj.orangenotes.core.data.DateFilterMode
import company.kunj.orangenotes.core.data.SmartFilter
import company.kunj.orangenotes.core.data.TagMatch
import company.kunj.orangenotes.core.data.TriState

/** The filter rows of the Smart Folder sheet, in Apple's order (cloud-only Shared / Mentions omitted). */
enum class SmartField(val label: String) {
    TAGS("Tags"),
    DATE_CREATED("Date Created"),
    DATE_EDITED("Date Edited"),
    CHECKLISTS("Checklists"),
    ATTACHMENTS("Attachments"),
    FOLDERS("Folders"),
    QUICK_NOTES("Quick Notes"),
    PINNED("Pinned Notes"),
    LOCKED("Locked Notes"),
}

/** Attachment options of the Attachments filter and the stored kinds each stands for. */
enum class AttachmentOption(val label: String, val kinds: List<String>) {
    ANY("Any", listOf("ANY")),
    PHOTOS_VIDEOS("Photos & Videos", listOf(AttachmentKind.IMAGE.name, AttachmentKind.VIDEO.name)),
    SCANS("Scans", listOf(AttachmentKind.SCAN.name)),
    DRAWINGS("Drawings", listOf(AttachmentKind.DRAWING.name)),
    AUDIO("Audio", listOf(AttachmentKind.AUDIO.name)),
    DOCUMENTS("Documents", listOf(AttachmentKind.FILE.name)),
}

/**
 * Immutable editor state behind the Smart Folder sheet. A field is "enabled" when its part of [filter] is active, or
 * when the user switched it on but has not picked a value yet ([pending]: Tags / Folders need a selection).
 */
data class SmartFilterEditorState(
    val name: String = "",
    val filter: SmartFilter = SmartFilter(),
    val pending: Set<SmartField> = emptySet(),
) {
    fun isActive(field: SmartField): Boolean = when (field) {
        SmartField.TAGS -> filter.tags.isNotEmpty()
        SmartField.DATE_CREATED -> filter.created != DateFilterMode.OFF
        SmartField.DATE_EDITED -> filter.edited != DateFilterMode.OFF
        SmartField.CHECKLISTS -> filter.checklists != ChecklistFilter.OFF
        SmartField.ATTACHMENTS -> filter.attachmentKinds.isNotEmpty()
        SmartField.FOLDERS -> filter.folderIds.isNotEmpty()
        SmartField.QUICK_NOTES -> filter.quickNotes != TriState.OFF
        SmartField.PINNED -> filter.pinned != TriState.OFF
        SmartField.LOCKED -> filter.locked != TriState.OFF
    }

    fun isEnabled(field: SmartField): Boolean = isActive(field) || field in pending

    val enabledFields: List<SmartField> get() = SmartField.entries.filter { isEnabled(it) }
    val availableFields: List<SmartField> get() = SmartField.entries.filter { !isEnabled(it) }

    /** Savable: named, and at least one filter actually constrains notes. */
    val isValid: Boolean get() = name.isNotBlank() && SmartField.entries.any { isActive(it) }

    fun withName(value: String) = copy(name = value)
    fun withMatchAll(all: Boolean) = copy(filter = filter.copy(matchAll = all))

    /** Switches a field on with Apple's first option as the default value. */
    fun enable(field: SmartField): SmartFilterEditorState = when (field) {
        SmartField.TAGS, SmartField.FOLDERS -> copy(pending = pending + field)
        SmartField.DATE_CREATED -> copy(filter = filter.copy(created = DateFilterMode.TODAY))
        SmartField.DATE_EDITED -> copy(filter = filter.copy(edited = DateFilterMode.TODAY))
        SmartField.CHECKLISTS -> copy(filter = filter.copy(checklists = ChecklistFilter.ANY))
        SmartField.ATTACHMENTS -> copy(filter = filter.copy(attachmentKinds = AttachmentOption.ANY.kinds))
        SmartField.QUICK_NOTES -> copy(filter = filter.copy(quickNotes = TriState.INCLUDE))
        SmartField.PINNED -> copy(filter = filter.copy(pinned = TriState.INCLUDE))
        SmartField.LOCKED -> copy(filter = filter.copy(locked = TriState.INCLUDE))
    }

    fun disable(field: SmartField): SmartFilterEditorState = copy(
        pending = pending - field,
        filter = when (field) {
            SmartField.TAGS -> filter.copy(tags = emptyList())
            SmartField.DATE_CREATED -> filter.copy(created = DateFilterMode.OFF)
            SmartField.DATE_EDITED -> filter.copy(edited = DateFilterMode.OFF)
            SmartField.CHECKLISTS -> filter.copy(checklists = ChecklistFilter.OFF)
            SmartField.ATTACHMENTS -> filter.copy(attachmentKinds = emptyList())
            SmartField.FOLDERS -> filter.copy(folderIds = emptyList())
            SmartField.QUICK_NOTES -> filter.copy(quickNotes = TriState.OFF)
            SmartField.PINNED -> filter.copy(pinned = TriState.OFF)
            SmartField.LOCKED -> filter.copy(locked = TriState.OFF)
        },
    )

    fun toggleTag(tag: String): SmartFilterEditorState {
        val has = filter.tags.any { it.equals(tag, true) }
        val tags = if (has) filter.tags.filterNot { it.equals(tag, true) } else filter.tags + tag
        return copy(filter = filter.copy(tags = tags), pending = pending + SmartField.TAGS)
    }

    fun withTagMatch(match: TagMatch) = copy(filter = filter.copy(tagMatch = match))
    fun withCreated(mode: DateFilterMode) = copy(filter = filter.copy(created = mode))
    fun withEdited(mode: DateFilterMode) = copy(filter = filter.copy(edited = mode))
    fun withChecklists(mode: ChecklistFilter) = copy(filter = filter.copy(checklists = mode))

    fun toggleFolder(id: String): SmartFilterEditorState {
        val ids = if (id in filter.folderIds) filter.folderIds - id else filter.folderIds + id
        return copy(filter = filter.copy(folderIds = ids), pending = pending + SmartField.FOLDERS)
    }

    fun hasAttachmentOption(o: AttachmentOption): Boolean = filter.attachmentKinds.containsAll(o.kinds)

    /** "Any" is exclusive; specific kinds combine. Clearing the last specific kind falls back to "Any". */
    fun toggleAttachment(o: AttachmentOption): SmartFilterEditorState {
        if (o == AttachmentOption.ANY) return copy(filter = filter.copy(attachmentKinds = AttachmentOption.ANY.kinds))
        val current = filter.attachmentKinds.filter { it != "ANY" }
        val next = if (current.containsAll(o.kinds)) current - o.kinds.toSet() else (current + o.kinds).distinct()
        return copy(filter = filter.copy(attachmentKinds = next.ifEmpty { AttachmentOption.ANY.kinds }))
    }

    fun withTri(field: SmartField, value: TriState): SmartFilterEditorState = when (field) {
        SmartField.QUICK_NOTES -> copy(filter = filter.copy(quickNotes = value))
        SmartField.PINNED -> copy(filter = filter.copy(pinned = value))
        SmartField.LOCKED -> copy(filter = filter.copy(locked = value))
        else -> this
    }

    fun tri(field: SmartField): TriState = when (field) {
        SmartField.QUICK_NOTES -> filter.quickNotes
        SmartField.PINNED -> filter.pinned
        SmartField.LOCKED -> filter.locked
        else -> TriState.OFF
    }

    /** Value shown on the right of an enabled filter row. */
    fun valueLabel(field: SmartField, folderNames: Map<String, String> = emptyMap()): String = when (field) {
        SmartField.TAGS -> when {
            filter.tags.isEmpty() -> "Select Tags"
            filter.tagMatch == TagMatch.ALL -> "All Selected Tags"
            else -> "Any Selected Tag"
        }
        SmartField.DATE_CREATED -> dateLabel(filter.created)
        SmartField.DATE_EDITED -> dateLabel(filter.edited)
        SmartField.CHECKLISTS -> checklistLabel(filter.checklists)
        SmartField.ATTACHMENTS -> AttachmentOption.entries.filter { hasAttachmentOption(it) }.joinToString(", ") { it.label }.ifEmpty { "Any" }
        SmartField.FOLDERS -> when (filter.folderIds.size) {
            0 -> "Select Folders"
            1 -> folderNames[filter.folderIds[0]] ?: "1 Folder"
            else -> "${filter.folderIds.size} Folders"
        }
        SmartField.QUICK_NOTES, SmartField.PINNED, SmartField.LOCKED -> triLabel(tri(field))
    }

    /** The filter to store: pending-but-empty fields contribute nothing. */
    fun result(): SmartFilter = filter

    companion object {
        val dateModes = DateFilterMode.entries.filter { it != DateFilterMode.OFF }
        val checklistModes = ChecklistFilter.entries.filter { it != ChecklistFilter.OFF }

        fun dateLabel(m: DateFilterMode): String = when (m) {
            DateFilterMode.OFF -> "Off"
            DateFilterMode.TODAY -> "Today"
            DateFilterMode.YESTERDAY -> "Yesterday"
            DateFilterMode.LAST_7_DAYS -> "Last 7 Days"
            DateFilterMode.LAST_30_DAYS -> "Last 30 Days"
            DateFilterMode.LAST_3_MONTHS -> "Last 3 Months"
            DateFilterMode.LAST_12_MONTHS -> "Last 12 Months"
        }

        fun checklistLabel(m: ChecklistFilter): String = when (m) {
            ChecklistFilter.OFF -> "Off"; ChecklistFilter.ANY -> "Any"; ChecklistFilter.UNCHECKED -> "Unchecked"; ChecklistFilter.CHECKED -> "Checked"
        }

        fun triLabel(t: TriState): String = when (t) { TriState.OFF -> "Off"; TriState.INCLUDE -> "Include"; TriState.EXCLUDE -> "Exclude" }

        fun forNew(name: String = "", tags: List<String> = emptyList()) =
            SmartFilterEditorState(name, SmartFilter(tags = tags), if (tags.isEmpty()) emptySet() else setOf(SmartField.TAGS))

        fun forExisting(name: String, filter: SmartFilter) = SmartFilterEditorState(name, filter)
    }
}
