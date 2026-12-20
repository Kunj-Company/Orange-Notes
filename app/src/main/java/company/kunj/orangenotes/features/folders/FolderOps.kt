package company.kunj.orangenotes.features.folders

import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.FolderNode
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SmartFilter
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun CoroutineScope.launchIo(block: suspend CoroutineScope.() -> Unit) = launch(Dispatchers.IO, block = block)
internal suspend fun onMain(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

/** Multi-step folder / tag operations built on the repository (kept out of the composables). */
object FolderOps {
    private val repo get() = AppGraph.repo

    /** Rename Tag: rewrites the tag in every note and in every Smart Folder that filters on it. */
    suspend fun renameTag(old: String, new: String) {
        val clean = new.trim().trimStart('#').replace(Regex("\\s+"), "-")
        if (clean.isEmpty() || clean == old) return
        repo.renameTag(old, clean)
        retagSmartFolders(old, clean)
    }

    /** Delete Tag: strips it from every note and Smart Folder (a Smart Folder left with no filter matches nothing). */
    suspend fun deleteTag(name: String) {
        repo.deleteTag(name)
        retagSmartFolders(name, null)
    }

    private suspend fun retagSmartFolders(old: String, new: String?) {
        for (f in repo.observeFolders().first()) {
            val filter = f.smartFilterJson?.let(repo::decodeSmart) ?: continue
            FolderLogic.retagFilter(filter, old, new)?.let { repo.updateSmartFilter(f.id, it) }
        }
    }

    /**
     * Convert to Smart Folder (irreversible, as on iOS): the folder's notes move to Notes and gain a tag named after the
     * folder; the folder itself becomes a Smart Folder filtering on that tag. Returns the tag used.
     */
    suspend fun convertToSmart(node: FolderNode): String {
        val tag = FolderLogic.tagNameFor(node.folder.name)
        for (n in repo.observeNotes(NoteFilter.Folder(node.folder.id)).first()) {
            if (n.tagList.none { it.equals(tag, true) }) {
                val doc = repo.getDocument(n.id)
                repo.saveDocument(n.id, doc.copy(blocks = doc.blocks + TextBlock(text = "#$tag")), touch = false)
            }
            repo.moveNote(n.id, SystemFolders.NOTES)
        }
        repo.updateSmartFilter(node.folder.id, SmartFilter(tags = listOf(tag)))
        return tag
    }

    /** Saves the Smart Folder sheet: creates a new Smart Folder or updates an existing one (name + filters). */
    suspend fun saveSmartFolder(request: SmartFolderRequest, state: SmartFilterEditorState): String {
        val id = request.folderId
        return if (id == null) repo.createFolder(state.name, request.parentId, state.result()).id
        else { repo.renameFolder(id, state.name); repo.updateSmartFilter(id, state.result()); id }
    }
}
