package company.kunj.orangenotes.features.capture

import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.R
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.integration.QuickNoteTileService
import company.kunj.orangenotes.features.noteslist.ui.GroupCaption

/** Settings › "Lock Screen": how to write a Quick Note without unlocking, with buttons into the right system screens. */
@Composable
fun LockScreenSettingsGroup() {
    val context = LocalContext.current
    GroupCaption("Lock Screen", header = true)
    GroupedCard(Modifier.padding(horizontal = 16.dp)) {
        val rows = buildList<Pair<String, () -> Unit>> {
            if (Build.VERSION.SDK_INT >= 33) add("Add Quick Note to Quick Settings" to { LockScreenSetup.addTile(context) })
            if (Build.VERSION.SDK_INT >= 34) add("Make Orange Notes Your Notes App" to { LockScreenSetup.requestNotesRole(context) })
            add("Lock Screen Shortcuts" to { LockScreenSetup.openLockScreenSettings(context) })
        }
        rows.forEachIndexed { i, (title, action) ->
            if (i > 0) RowSeparator()
            LinkRow(title, action)
        }
    }
    GroupCaption(LockScreenSetup.instructions())
}

@Composable
private fun LinkRow(title: String, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = OrangeType.body, color = c.accent, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        Icon(Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(24.dp))
    }
}

internal object LockScreenSetup {
    const val NOTES_ROLE = "android.app.role.NOTES"

    fun instructions(manufacturer: String = Build.MANUFACTURER): String {
        val base = "Write a Quick Note without unlocking: only a new, empty note opens over the lock screen, and it's saved to Quick Notes."
        val how = when {
            manufacturer.equals("samsung", true) ->
                " On Samsung: Settings › Lock screen › Shortcuts, then pick Orange Notes. The Quick Note tile in Quick Settings works on the lock screen too."
            manufacturer.equals("google", true) ->
                " On Pixel: make Orange Notes your Notes app, then Settings › Display › Lock screen › Shortcuts › Note-taking. The Quick Note tile works on the lock screen too."
            else -> " Add the Quick Note tile to Quick Settings, or (Android 14+) make Orange Notes your Notes app and choose the \"Note-taking\" lock screen shortcut."
        }
        return base + how
    }

    fun addTile(context: Context) {
        if (Build.VERSION.SDK_INT < 33) return
        val sbm = context.getSystemService(StatusBarManager::class.java) ?: return
        runCatching {
            sbm.requestAddTileService(
                ComponentName(context, QuickNoteTileService::class.java), context.getString(R.string.tile_quick_note),
                Icon.createWithResource(context, R.drawable.ic_tile_quick_note), context.mainExecutor,
            ) { result ->
                val msg = when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Quick Note tile added"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "The Quick Note tile is already in Quick Settings"
                    else -> null
                }
                msg?.let { Toast.makeText(context.applicationContext, it, Toast.LENGTH_SHORT).show() }
            }
        }.onFailure { open(context, Intent(Settings.ACTION_SETTINGS)) }
    }

    fun requestNotesRole(context: Context) {
        if (Build.VERSION.SDK_INT >= 34) {
            val rm = context.getSystemService(RoleManager::class.java)
            val requested = runCatching {
                if (rm != null && rm.isRoleAvailable(NOTES_ROLE)) {
                    if (rm.isRoleHeld(NOTES_ROLE)) { Toast.makeText(context, "Orange Notes is already your Notes app", Toast.LENGTH_SHORT).show(); return }
                    val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()
                    if (activity != null) { activity.startActivityForResult(rm.createRequestRoleIntent(NOTES_ROLE), 4711); true } else false
                } else false
            }.getOrDefault(false)
            if (requested) return
        }
        open(context, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }

    fun openLockScreenSettings(context: Context) {
        val candidates = listOf(
            Intent("android.settings.LOCK_SCREEN_SETTINGS"),
            Intent(Settings.ACTION_DISPLAY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (i in candidates) if (open(context, i)) return
    }

    private fun open(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)
}
