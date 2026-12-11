package app.diecut

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** Everyone's dates, shared by all the dates widgets: one JSON file in app storage. */
object DayBook {
    private fun file(ctx: Context) = File(ctx.filesDir, "dates.json")

    fun all(ctx: Context): List<Day> = try {
        val a = JSONArray(file(ctx).readText())
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            Day(
                id = o.getString("id"),
                name = o.getString("name"),
                month = o.getInt("month"),
                day = o.getInt("day"),
                kind = runCatching { Day.Kind.valueOf(o.getString("kind")) }.getOrDefault(Day.Kind.BIRTHDAY),
                message = o.optString("message"),
                source = o.optString("source").ifEmpty { null },
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun save(ctx: Context, days: List<Day>) {
        val a = JSONArray()
        for (d in days) a.put(JSONObject().apply {
            put("id", d.id); put("name", d.name); put("month", d.month); put("day", d.day)
            put("kind", d.kind.name); put("message", d.message); put("source", d.source ?: "")
        })
        file(ctx).writeText(a.toString())
        WidgetDraw.drawAll(ctx)
    }

    fun put(ctx: Context, d: Day) = save(ctx, all(ctx).filter { it.id != d.id } + d)

    fun remove(ctx: Context, id: String) = save(ctx, all(ctx).filter { it.id != id })

    fun newId(): String = UUID.randomUUID().toString()

    /** The dates a countdown widget follows: all of them, or the ones chosen for it. */
    fun forWidget(ctx: Context, w: Widget?): List<Day> {
        if (w?.sample == true) return Samples.days()
        val all = all(ctx)
        return if (w == null || w.allDates) all else all.filter { it.id in w.dates }
    }
}

/** Birthdays and anniversaries already in the phone's contacts (Google contacts sync them there). */
object ContactDates {
    fun allowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun read(ctx: Context): List<Day> {
        if (!allowed(ctx)) return emptyList()
        val out = mutableListOf<Day>()
        ctx.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data.LOOKUP_KEY,
                ContactsContract.Data.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Event.START_DATE,
                ContactsContract.CommonDataKinds.Event.TYPE,
                ContactsContract.CommonDataKinds.Event.LABEL,
            ),
            "${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                out += day(c.getString(0) ?: continue, c.getString(1) ?: continue, c.getString(2), c.getInt(3), c.getString(4)) ?: continue
            }
        }
        return out.distinctBy { it.source }.sortedBy { it.name.lowercase() }
    }

    /** A contact's event as a date ([key] is its lookup key, so the same one is not added twice). */
    fun day(key: String, name: String, start: String?, type: Int, label: String?): Day? {
        val (month, day) = monthDay(start ?: return null) ?: return null
        val kind = when (type) {
            ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY -> Day.Kind.BIRTHDAY
            ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY -> Day.Kind.ANNIVERSARY
            else -> Day.Kind.SPECIAL
        }
        val shown = if (kind == Day.Kind.SPECIAL && !label.isNullOrBlank()) "$name's $label" else name
        return Day(DayBook.newId(), shown, month, day, kind, source = "$key|$type")
    }

    fun monthDay(s: String) = Upcoming.monthDay(s)
}

/**
 * One contact chosen in the system's contact picker, which needs no
 * permission: the picker lets the app read that one contact. Its name is
 * always there; its birthday and anniversary only where the phone's
 * contacts let the picked contact's details be read too, so [Picked.days]
 * may be empty and the date is then set by hand.
 */
object ContactPick {
    class Picked(val name: String, val days: List<Day>)

    fun read(ctx: Context, contact: Uri): Picked? {
        val r = ctx.contentResolver
        var name: String? = null
        var key: String? = null
        try {
            r.query(contact, arrayOf(ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.LOOKUP_KEY), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    key = c.getString(1)
                }
            }
        } catch (e: Exception) {
            return null
        }
        val who = name?.takeIf { it.isNotBlank() } ?: return null
        val days = mutableListOf<Day>()
        val lookup = key
        if (lookup != null) try {
            val event = ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE
            r.query(
                Uri.withAppendedPath(contact, ContactsContract.Contacts.Entity.CONTENT_DIRECTORY),
                arrayOf(
                    ContactsContract.CommonDataKinds.Event.START_DATE,
                    ContactsContract.CommonDataKinds.Event.TYPE,
                    ContactsContract.CommonDataKinds.Event.LABEL,
                ),
                "${ContactsContract.Contacts.Entity.MIMETYPE}=?", arrayOf(event), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    days += ContactDates.day(lookup, who, c.getString(0), c.getInt(1), c.getString(2)) ?: continue
                }
            }
        } catch (e: Exception) {
            // Not allowed past the contact itself (a SecurityException): the name will do.
        }
        return Picked(who, days.distinctBy { it.source })
    }
}

/** The reminder on the day: whether it's on, and when (9:00 unless changed in Settings). */
object Reminders {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun on(ctx: Context): Boolean = prefs(ctx).getBoolean("remind", true)

    fun time(ctx: Context): LocalTime = LocalTime.of(prefs(ctx).getInt("remindHour", 9).coerceIn(0, 23), prefs(ctx).getInt("remindMinute", 0).coerceIn(0, 59))

    fun set(ctx: Context, on: Boolean, time: LocalTime) {
        prefs(ctx).edit().putBoolean("remind", on).putInt("remindHour", time.hour).putInt("remindMinute", time.minute).apply()
        DayAlarms.schedule(ctx)
    }

    /** "9:00 am" or "09:00", as the phone writes times. */
    fun label(ctx: Context, t: LocalTime = time(ctx)): String =
        android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date.from(LocalDate.now().atTime(t).atZone(ZoneId.systemDefault()).toInstant()))
}

/**
 * Two inexact daily alarms (no exact-alarm permission): just after midnight
 * every dates widget moves on to the new day, and at the reminder time (nine
 * unless changed) any date that is today becomes a notification.
 */
object DayAlarms {
    const val ACTION_MIDNIGHT = "app.diecut.MIDNIGHT"
    const val ACTION_MORNING = "app.diecut.MORNING"
    private const val CHANNEL = "dates"

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val now = LocalDateTime.now()
        fun at(time: LocalTime): Long {
            var t = now.toLocalDate().atTime(time)
            if (!t.isAfter(now)) t = t.plusDays(1)
            return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        am.setWindow(AlarmManager.RTC_WAKEUP, at(LocalTime.of(0, 0, 30)), 10 * 60_000L, pending(ctx, ACTION_MIDNIGHT))
        if (Reminders.on(ctx)) {
            am.setWindow(AlarmManager.RTC_WAKEUP, at(Reminders.time(ctx)), 15 * 60_000L, pending(ctx, ACTION_MORNING))
        } else {
            am.cancel(pending(ctx, ACTION_MORNING))
        }
    }

    private fun pending(ctx: Context, action: String) = PendingIntent.getBroadcast(
        ctx, action.hashCode(), Intent(ctx, DayReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Today's dates as notifications, each with its message. */
    fun remind(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!Reminders.on(ctx) || !nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.dates_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val today = Upcoming.groups(DayBook.all(ctx), LocalDate.now(), 1).firstOrNull()?.takeIf { it.daysAway == 0 } ?: return
        for (d in today.people) {
            val open = PendingIntent.getActivity(
                ctx, d.id.hashCode(), Intent(ctx, CelebrateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(ctx.getString(R.string.dates_notify_title, Upcoming.occasion(listOf(d))))
                .setContentText(d.message.ifBlank { ctx.getString(R.string.dates_notify_text, d.name) })
                .setStyle(Notification.BigTextStyle().bigText(d.message.ifBlank { ctx.getString(R.string.dates_notify_text, d.name) }))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            nm.notify(d.id.hashCode(), n)
        }
    }
}

class DayReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            DayAlarms.ACTION_MIDNIGHT -> WidgetDraw.drawAll(ctx)
            DayAlarms.ACTION_MORNING -> DayAlarms.remind(ctx)
            else -> WidgetDraw.drawAll(ctx) // booted, or the clock or time zone changed
        }
        DayAlarms.schedule(ctx)
    }
}
