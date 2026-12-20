package company.kunj.orangenotes.features.folders

import company.kunj.orangenotes.core.data.FolderNode
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.SmartFilter
import company.kunj.orangenotes.core.data.SystemFolders

/** Pure helpers for the folder tree shown on the Folders screen and in folder pickers. */
object FolderLogic {
    /** Hides every node that sits under a collapsed ancestor. [nodes] is the depth-first tree from the repository. */
    fun visible(nodes: List<FolderNode>, collapsed: Collection<String>): List<FolderNode> {
        val out = ArrayList<FolderNode>()
        var hideDeeperThan: Int? = null
        for (n in nodes) {
            hideDeeperThan?.let { if (n.depth <= it) hideDeeperThan = null }
            if (hideDeeperThan != null) continue
            out += n
            if (n.hasChildren && n.folder.id in collapsed) hideDeeperThan = n.depth
        }
        return out
    }

    fun toggleCollapsed(collapsed: List<String>, id: String): List<String> = if (id in collapsed) collapsed - id else collapsed + id

    /** Ids of [id]'s subtree (excluding itself), read off the depth-first list. */
    fun descendants(nodes: List<FolderNode>, id: String): Set<String> {
        val i = nodes.indexOfFirst { it.folder.id == id }
        if (i < 0) return emptySet()
        val depth = nodes[i].depth
        return nodes.drop(i + 1).takeWhile { it.depth > depth }.mapTo(LinkedHashSet()) { it.folder.id }
    }

    /** Folders a note can be moved into: everything except Smart Folders. */
    fun noteTargets(nodes: List<FolderNode>): List<FolderNode> = nodes.filter { !it.isSmart }

    /** Folders [movingId] can be nested under: not itself, not its own subtree, not Smart Folders, not Quick Notes. */
    fun folderTargets(nodes: List<FolderNode>, movingId: String): List<FolderNode> {
        val banned = descendants(nodes, movingId) + movingId
        return nodes.filter { it.folder.id !in banned && !it.isSmart && it.folder.id != SystemFolders.QUICK_NOTES }
    }

    /** New id order after dragging [fromId] to the slot of [toId]; unchanged when either is unknown. */
    fun reorder(ids: List<String>, fromId: String, toId: String): List<String> {
        val from = ids.indexOf(fromId); val to = ids.indexOf(toId)
        if (from < 0 || to < 0 || from == to) return ids
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Tag name iOS gives the notes of a folder converted to a Smart Folder: one word, letters/digits/-/_ only. */
    fun tagNameFor(folderName: String): String =
        folderName.trim().replace(Regex("\\s+"), "-").filter { it.isLetterOrDigit() || it == '-' || it == '_' }.trim('-').ifEmpty { "folder" }

    /** Why a folder cannot become a Smart Folder, or null when it can (iOS: no subfolders, no locked notes, not a system folder). */
    fun convertBlocker(node: FolderNode, notesInFolder: List<NoteSummary>): String? = when {
        node.isSystem -> "The ${node.folder.name} folder can't be converted to a Smart Folder."
        node.isSmart -> "This is already a Smart Folder."
        node.hasChildren -> "Folders that contain subfolders can't be converted to Smart Folders."
        notesInFolder.any { it.locked } -> "Folders that contain locked notes can't be converted to Smart Folders."
        else -> null
    }

    /** Smart Folder filters after a tag was renamed (new != null) or deleted (new == null); null when nothing changes. */
    fun retagFilter(filter: SmartFilter, old: String, new: String?): SmartFilter? {
        if (filter.tags.none { it.equals(old, true) }) return null
        val tags = filter.tags.mapNotNull { if (it.equals(old, true)) new else it }.distinctBy { it.lowercase() }
        return filter.copy(tags = tags)
    }
}
