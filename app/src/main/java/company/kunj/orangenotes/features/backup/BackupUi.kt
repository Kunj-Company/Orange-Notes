package company.kunj.orangenotes.features.backup

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.backup.BackupManager.ImportMode
import company.kunj.orangenotes.features.noteslist.ui.AlertButton
import company.kunj.orangenotes.features.noteslist.ui.AlertSpec
import company.kunj.orangenotes.features.noteslist.ui.AlertStyle
import company.kunj.orangenotes.features.noteslist.ui.Dialogs
import company.kunj.orangenotes.features.noteslist.ui.GroupCaption
import company.kunj.orangenotes.features.noteslist.ui.PromptSpec
import company.kunj.orangenotes.features.noteslist.ui.findFragmentActivity
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.features.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

internal fun appVersion(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

/** "Export Backup…" / "Import Backup…" rows for Settings, with the whole flow (locked notes, passwords, merge or replace). */
@Composable
fun BackupGroup(dialogs: Dialogs, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var exportPassword by remember { mutableStateOf<CharArray?>(null) }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        val pw = exportPassword; exportPassword = null
        if (uri == null) { pw?.fill('\u0000'); return@rememberLauncherForActivityResult }
        scope.launch {
            busy = "Exporting…"
            val r = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { BackupManager.export(it, appVersion(context), pw) }
            }
            pw?.fill('\u0000'); busy = null
            r.onSuccess { res ->
                val parts = buildList {
                    add(plural(res.notes, "note")); add(plural(res.folders, "folder")); add(plural(res.attachments, "attachment"))
                }.joinToString(", ")
                val skipped = if (res.lockedSkipped > 0) "\n${plural(res.lockedSkipped, "locked note")} left out." else ""
                dialogs.info("Backup Saved", "$parts.$skipped")
            }.onFailure { dialogs.info("Couldn't Save Backup", it.message ?: "Something went wrong while writing the file.") }
        }
    }

    fun askExportPassword() {
        dialogs.prompt = PromptSpec(
            "Backup Password", "Locked notes are encrypted in the backup with this password. You'll need it to import them.",
            placeholder = "Password", confirmLabel = "Next", password = true,
        ) { first ->
            if (first.length < 4) { dialogs.info("Password Too Short", "Use at least 4 characters."); return@PromptSpec }
            dialogs.prompt = PromptSpec("Verify Password", "Enter the password again.", placeholder = "Password", confirmLabel = "Export", password = true) { second ->
                if (second != first) dialogs.info("Passwords Don't Match", "Try exporting again.")
                else { exportPassword = first.toCharArray(); createDoc.launch(BackupManager.suggestedFileName()) }
            }
        }
    }

    fun startExport() = scope.launch {
        val locked = BackupManager.countLocked()
        if (locked == 0) { createDoc.launch(BackupManager.suggestedFileName()); return@launch }
        dialogs.alert = AlertSpec(
            "Include Locked Notes?",
            "You have ${plural(locked, "locked note")}. To include them, confirm it's you and choose a backup password.",
            listOf(
                AlertButton("Include Locked Notes", AlertStyle.PRIMARY) {
                    val activity = context.findFragmentActivity()
                    if (activity == null) askExportPassword()
                    else NoteLock.authenticate(activity, "Export locked notes") { ok -> if (ok) askExportPassword() }
                },
                AlertButton("Skip Locked Notes") { createDoc.launch(BackupManager.suggestedFileName()) },
                AlertButton("Cancel", AlertStyle.CANCEL),
            ),
        )
    }

    fun runImport(file: File, mode: ImportMode, password: CharArray?) = scope.launch {
        busy = "Importing…"
        val r = runCatching { BackupManager.import(file, mode, password) }
        busy = null
        r.onSuccess { res ->
            file.delete()
            WidgetUpdater.notifyChanged(context)
            val lines = buildList {
                add("${plural(res.added, "note")} added" + if (res.updated > 0) ", ${res.updated} updated." else ".")
                if (res.unchanged > 0) add("${plural(res.unchanged, "note")} already up to date.")
                if (res.lockedSkipped > 0) add("${plural(res.lockedSkipped, "locked note")} skipped.")
            }
            dialogs.info("Import Complete", lines.joinToString("\n"))
        }.onFailure { e ->
            if (e is BackupManager.WrongPasswordException) dialogs.info("Incorrect Password", "Nothing was imported.")
            else { file.delete(); dialogs.info("Couldn't Import", e.message ?: "The backup could not be read.") }
        }
    }

    fun askImportPassword(file: File, m: BackupManager.Manifest, mode: ImportMode) {
        dialogs.prompt = PromptSpec(
            "Backup Password", "Enter the password used when this backup was made.", placeholder = "Password", confirmLabel = "Import", password = true,
        ) { pw ->
            if (BackupManager.checkPassword(m, pw.toCharArray())) runImport(file, mode, pw.toCharArray())
            else dialogs.alert = AlertSpec(
                "Incorrect Password", "The locked notes can't be opened with that password.",
                listOf(
                    AlertButton("Try Again", AlertStyle.PRIMARY) { askImportPassword(file, m, mode) },
                    AlertButton("Skip Locked Notes") { runImport(file, mode, null) },
                    AlertButton("Cancel", AlertStyle.CANCEL) { file.delete() },
                ),
            )
        }
    }

    fun proceed(file: File, m: BackupManager.Manifest, mode: ImportMode) {
        if (m.lockedNotes == 0) { runImport(file, mode, null); return }
        dialogs.alert = AlertSpec(
            "Locked Notes", "This backup has ${plural(m.lockedNotes, "locked note")}. Enter the backup password to import them.",
            listOf(
                AlertButton("Enter Password", AlertStyle.PRIMARY) { askImportPassword(file, m, mode) },
                AlertButton("Skip Locked Notes") { runImport(file, mode, null) },
                AlertButton("Cancel", AlertStyle.CANCEL) { file.delete() },
            ),
        )
    }

    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = "Reading…"
            val file = File(context.cacheDir, "import-backup.zip")
            val m = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { i -> file.outputStream().use { o -> i.copyTo(o) } }
                    BackupManager.inspect(file)
                }
            }
            busy = null
            m.onFailure { file.delete(); dialogs.info("Can't Import", it.message ?: "This file isn't an Orange Notes backup.") }
            m.onSuccess { man ->
                val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(man.createdAt))
                val what = listOf(plural(man.notes, "note"), plural(man.folders, "folder"), plural(man.attachments, "attachment")).joinToString(" · ")
                dialogs.alert = AlertSpec(
                    "Import Backup?", "Made $date\n$what\n\nAdd keeps your notes and adds the backup's. Replace deletes everything on this phone first.",
                    listOf(
                        AlertButton("Add to My Notes", AlertStyle.PRIMARY) { proceed(file, man, ImportMode.MERGE) },
                        AlertButton("Replace All…", AlertStyle.DESTRUCTIVE) {
                            dialogs.confirm(
                                "Replace All Notes?", "Every note, folder and attachment on this phone will be deleted and replaced by the backup. This can't be undone.",
                                "Replace",
                            ) { proceed(file, man, ImportMode.REPLACE) }
                        },
                        AlertButton("Cancel", AlertStyle.CANCEL) { file.delete() },
                    ),
                )
            }
        }
    }

    Column(modifier.fillMaxWidth()) {
        GroupCaption("Backup", header = true)
        GroupedCard(Modifier.padding(horizontal = 16.dp)) {
            ActionRow(Icons.Rounded.Upload, "Export Backup…", enabled = busy == null) { startExport() }
            RowSeparator(52.dp)
            ActionRow(Icons.Rounded.Download, "Import Backup…", enabled = busy == null) {
                openDoc.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            }
        }
        GroupCaption(
            busy ?: "Saves every note, folder, attachment and setting to one .zip file you can keep in Files or Google Drive, " +
                "then bring it back here or onto a new phone.",
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, enabled: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.accent.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(22.dp))
        Text(title, style = OrangeType.body, color = c.accent.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.padding(start = 14.dp).weight(1f))
        if (!enabled) CircularProgressIndicator(Modifier.size(18.dp), color = c.secondaryLabel, strokeWidth = 2.dp)
    }
}
