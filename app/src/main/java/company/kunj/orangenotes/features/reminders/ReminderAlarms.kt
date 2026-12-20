package company.kunj.orangenotes.features.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import company.kunj.orangenotes.MainActivity
import company.kunj.orangenotes.R
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderState
import kotlinx.coroutines.launch
import java.time.Instant

/** AlarmManager scheduling + the "Reminders" notification channel. Everything stays on the device. */
object ReminderAlarms {
    const val CHANNEL_ID = "reminders"
    const val ACTION_FIRE = "company.kunj.orangenotes.reminders.FIRE"
    const val ACTION_COMPLETE = "company.kunj.orangenotes.reminders.COMPLETE"
    const val ACTION_SNOOZE = "company.kunj.orangenotes.reminders.SNOOZE"
    const val EXTRA_ID = "reminder_id"
    const val EXTRA_MINUTES = "snooze_minutes"
    /** Snooze until 9:00 tomorrow. */
    const val SNOOZE_TOMORROW = -1L
    /** Extra on the MainActivity intent a reminder notification opens (no linked note): show the Reminders screen. */
    const val EXTRA_OPEN_REMINDERS = "company.kunj.orangenotes.OPEN_REMINDERS"

    private val ctx: Context get() = AppGraph.appContext

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerts for reminders you set or accepted from your notes"
                enableVibration(true)
            }
        )
    }

    private fun uri(id: String) = Uri.parse("orangenotes-reminder://$id")

    private fun fireIntent(id: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, id.hashCode(), Intent(ctx, ReminderAlarmReceiver::class.java).setAction(ACTION_FIRE).setData(uri(id)).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canScheduleExact(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return runCatching { ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }.getOrDefault(false)
    }

    /** (Re)schedules the alarm of an active reminder, or cancels it when there is nothing to fire. */
    fun schedule(r: ReminderEntity) {
        if (!AppGraph.isInitialised) return
        val at = ReminderRules.fireAt(r, ReminderStore.zone())
        if (r.state != ReminderState.ACTIVE || r.deleted || at == null || at <= ReminderStore.clock()) { cancel(r.id); return }
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = fireIntent(r.id)
        runCatching {
            if (canScheduleExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }.onFailure { runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) } }
    }

    fun cancel(id: String) {
        if (!AppGraph.isInitialised) return
        ctx.getSystemService(AlarmManager::class.java)?.cancel(fireIntent(id))
    }

    fun cancelNotification(id: String) {
        if (!AppGraph.isInitialised) return
        NotificationManagerCompat.from(ctx).cancel(id.hashCode())
    }

    /** After boot, a clock / time-zone change or an app update. */
    suspend fun rescheduleAll() {
        for (r in AppGraph.db.reminders().all()) if (r.state == ReminderState.ACTIVE) schedule(r)
    }

    fun notificationsAllowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Text of a reminder notification. Locked notes never reveal their title or content. */
    data class NotificationText(val title: String, val body: String)

    suspend fun notificationText(r: ReminderEntity, is24h: Boolean): NotificationText {
        val note = r.noteId?.let { AppGraph.repo.getNote(it) }?.takeIf { it.deletedAt == null }
        val noteLabel = when {
            note == null -> null
            note.locked -> "Locked Note"
            else -> note.title.ifBlank { "New Note" }
        }
        val at = ReminderRules.fireAt(r, ReminderStore.zone())
        val time = if (r.allDay) "Today" else at?.let {
            ReminderRules.timeLabel(Instant.ofEpochMilli(r.dueAt ?: it).atZone(ReminderStore.zone()).toLocalTime(), is24h)
        }
        return NotificationText(r.title, listOfNotNull(noteLabel, time).joinToString(" · "))
    }

    suspend fun show(context: Context, r: ReminderEntity) {
        if (!notificationsAllowed(context)) return
        createChannel(context)
        val is24h = android.text.format.DateFormat.is24HourFormat(context)
        val text = notificationText(r, is24h)
        val nid = r.id.hashCode()
        val note = r.noteId?.let { AppGraph.repo.getNote(it) }?.takeIf { it.deletedAt == null }
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).setData(uri(r.id))
        if (note != null) open.putExtra(MainActivity.EXTRA_NOTE_ID, note.id) else open.putExtra(EXTRA_OPEN_REMINDERS, true)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val content = PendingIntent.getActivity(context, nid, open, flags)
        fun action(action: String, minutes: Long, code: Int) = PendingIntent.getBroadcast(
            context, nid * 8 + code,
            Intent(context, ReminderActionReceiver::class.java).setAction(action).setData(uri(r.id)).putExtra(EXTRA_ID, r.id).putExtra(EXTRA_MINUTES, minutes),
            flags,
        )
        val more = PendingIntent.getActivity(
            context, nid * 8 + 5,
            Intent(context, SnoozeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).setData(uri(r.id)).putExtra(EXTRA_ID, r.id),
            flags,
        )
        val public = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder).setContentTitle("Reminder").setContentText("Open Orange Notes to see it")
            .setColor(0xFFFF8D28.toInt()).build()
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setColor(0xFFFF8D28.toInt())
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setAutoCancel(true)
            .setWhen(ReminderRules.fireAt(r, ReminderStore.zone()) ?: System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(content)
            .addAction(0, "Complete", action(ACTION_COMPLETE, 0, 1))
            .addAction(0, "In 10 min", action(ACTION_SNOOZE, 10, 2))
            .addAction(0, "Snooze…", more)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(nid, n) }
    }
}

/** Fires when a reminder is due. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ReminderAlarms.EXTRA_ID) ?: return
        val pending: PendingResult? = goAsync()
        AppGraph.appScope.launch {
            try {
                val r = AppGraph.db.reminders().get(id)
                if (r != null && r.state == ReminderState.ACTIVE && !r.deleted) {
                    ReminderAlarms.show(context, r)
                    // A snooze is one-shot: the reminder keeps its own due date afterwards.
                    if (r.snoozedUntil != null) AppGraph.db.reminders().upsert(r.copy(snoozedUntil = null))
                }
            } finally { pending?.finish() }
        }
    }
}

/** Complete / Snooze buttons on a reminder notification. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ReminderAlarms.EXTRA_ID) ?: return
        val pending: PendingResult? = goAsync()
        ReminderAlarms.cancelNotification(id)
        AppGraph.appScope.launch {
            try {
                when (intent.action) {
                    ReminderAlarms.ACTION_COMPLETE -> ReminderStore.complete(id)
                    ReminderAlarms.ACTION_SNOOZE -> ReminderStore.snooze(id, snoozeTarget(intent.getLongExtra(ReminderAlarms.EXTRA_MINUTES, 10)))
                }
            } finally { pending?.finish() }
        }
    }

    companion object {
        fun snoozeTarget(minutes: Long): Long {
            val now = ReminderStore.clock()
            return if (minutes == ReminderAlarms.SNOOZE_TOMORROW) ReminderRules.tomorrowMorning(now, ReminderStore.zone()) else ReminderRules.minutesFrom(now, minutes)
        }
    }
}

/** Puts alarms back after a reboot, a clock or time-zone change, an update, or a change of the exact-alarm permission. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!AppGraph.isInitialised) return
        val pending: PendingResult? = goAsync()
        AppGraph.appScope.launch {
            try { ReminderAlarms.createChannel(context); ReminderAlarms.rescheduleAll() } finally { pending?.finish() }
        }
    }
}
