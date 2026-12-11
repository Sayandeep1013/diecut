package app.diecut

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The pure arithmetic, kept free of Android so it can be unit tested. */
object Timing {
    /** Whether a widget with [count] photos, turning every [minutes], is due to move on. */
    fun due(count: Int, minutes: Int, last: Long, now: Long): Boolean =
        count > 1 && minutes > 0 && now - last >= minutes * 60_000L - 60_000L

    /** Whether a widget last [old] ("320x60" dp) is now resized to [w] x [h]: more than a few dp either way. */
    fun resized(old: String, w: Int, h: Int): Boolean {
        val (ow, oh) = old.split("x").map { it.toIntOrNull() ?: return true }
        return kotlin.math.abs(ow - w) > 4 || kotlin.math.abs(oh - h) > 4
    }
}

/**
 * The sizes a widget is drawn at. A launcher shows a widget at a few sizes
 * (on its side, on a folding phone's other screen), and a face drawn for one
 * would be stretched to fit another, so each gets its own.
 */
object Sizes {
    /** The launcher's [sizes] (w to h, dp), sizes within [near] dp of one already kept dropped, at most [cap]. */
    fun distinct(sizes: List<Pair<Float, Float>>, cap: Int = 3, near: Float = 4f): List<Pair<Float, Float>> {
        val kept = mutableListOf<Pair<Float, Float>>()
        for (s in sizes) {
            if (s.first <= 0f || s.second <= 0f) continue
            if (kept.any { abs(it.first - s.first) <= near && abs(it.second - s.second) <= near }) continue
            kept += s
            if (kept.size == cap) break
        }
        return kept
    }

    /**
     * Pixels per dp for faces of [sizes] (dp) drawn together: [density] but no
     * more than [most], no face over [facePixels] pixels, and all of them
     * together within [totalPixels], since a widget's bitmaps share one limit.
     */
    fun scale(sizes: List<Pair<Float, Float>>, density: Float, most: Float, facePixels: Float, totalPixels: Float): Float {
        var u = min(density, most)
        if (sizes.isEmpty()) return u
        val biggest = sizes.maxOf { it.first * it.second }
        val all = sizes.sumOf { (it.first * it.second).toDouble() }.toFloat()
        u = min(u, sqrt(facePixels / biggest))
        u = min(u, sqrt(totalPixels / all))
        return u
    }

    /** How many bitmap pixels a widget may send: the system allows a screenful and a half (of 4-byte pixels); keep a margin. */
    fun budget(screenWidth: Int, screenHeight: Int): Float = screenWidth.toFloat() * screenHeight * 1.5f * 0.6f
}

/** Which of the four size classes a widget of [w] x [h] dp is: long ones wide or tall, big ones large. */
object Classes {
    fun of(w: Float, h: Float): SizeClass {
        if (w <= 0f || h <= 0f) return SizeClass.SMALL
        val aspect = w / h
        return when {
            aspect >= 1.45f -> SizeClass.WIDE
            aspect <= 0.69f -> SizeClass.TALL
            min(w, h) >= 220f -> SizeClass.LARGE
            else -> SizeClass.SMALL
        }
    }
}

/** What a tap on a placed widget's face does: the table in docs/DESIGN.md. */
object Taps {
    /**
     * For [w], showing [photos] photos (those still on the phone) and [apps]
     * apps (those still installed); [today] is someone's day.
     */
    fun face(w: Widget, photos: Int, apps: Int, today: Boolean): Act = when (w.kind) {
        Kind.PHOTO -> when {
            photos == 0 -> Act.Editor(Start.PHOTOS)
            photos >= 2 && w.change == Change.TAP -> Act.Next
            else -> Act.Editor(Start.NONE)
        }
        Kind.CLOCK -> Act.Alarms
        Kind.COUNTDOWN -> if (today) Act.Celebrate else Act.Editor(Start.DATES)
        Kind.NOTE -> Act.Editor(Start.NOTE)
        Kind.APPS -> if (apps == 0) Act.Editor(Start.APPS) else Act.Editor(Start.NONE)
        Kind.COLLAGE -> if (photos == 0) Act.Editor(Start.PHOTOS) else Act.Editor(Start.NONE)
    }
}

/** How legible one colour is on another (WCAG contrast ratio, 1 to 21). Colours are ARGB ints; alpha is ignored. */
object Contrast {
    private fun channel(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    fun luminance(color: Int): Double =
        0.2126 * channel((color shr 16) and 0xFF) + 0.7152 * channel((color shr 8) and 0xFF) + 0.0722 * channel(color and 0xFF)

    fun ratio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}

object Grid {
    class Fit(val cols: Int, val rows: Int, val cellW: Float, val cellH: Float, val icon: Float)

    /**
     * The grid that gives [n] icons the biggest size in a [w] x [h] dp area,
     * with [labelH] dp under each icon for its name (0 for none).
     */
    fun fit(n: Int, w: Float, h: Float, labelH: Float, maxIcon: Float = 72f): Fit {
        var best = Fit(1, 1, w, h, 0f)
        for (cols in 1..max(1, n)) {
            val rows = ceil(max(1, n) / cols.toFloat()).toInt()
            val cw = w / cols
            val ch = h / rows
            val icon = min(min(cw, ch - labelH) * 0.86f, maxIcon)
            if (icon > best.icon) best = Fit(cols, rows, cw, ch, icon)
        }
        return best
    }

    /** How many evenly spaced steps of about [step] fit along [length] (at least [least]). */
    fun steps(length: Float, step: Float, least: Int): Int = max(least, Math.round(length / step))
}

/** A date to count down to: a birthday, an anniversary or any day that matters, every year. */
data class Day(
    val id: String,
    val name: String,
    val month: Int,
    val day: Int,
    val kind: Day.Kind = Day.Kind.BIRTHDAY,
    /** What to remember to say on the day. */
    val message: String = "",
    /** The contact it came from ("lookup key|type"), so an import is not repeated. */
    val source: String? = null,
) {
    enum class Kind(val label: String) { BIRTHDAY("Birthday"), ANNIVERSARY("Anniversary"), SPECIAL("Special day") }
}

object Upcoming {
    class Group(val date: java.time.LocalDate, val daysAway: Int, val people: List<Day>)

    /** When [d] next falls on or after [today] (29 February is kept on the 28th in other years). */
    fun next(d: Day, today: java.time.LocalDate): java.time.LocalDate {
        fun on(year: Int): java.time.LocalDate {
            val ym = java.time.YearMonth.of(year, d.month)
            return ym.atDay(min(d.day, ym.lengthOfMonth()))
        }
        val thisYear = on(today.year)
        return if (thisYear.isBefore(today)) on(today.year + 1) else thisYear
    }

    /** The coming dates in order, those on the same day together, the first [count] of them. */
    fun groups(days: List<Day>, today: java.time.LocalDate, count: Int): List<Group> =
        days.groupBy { next(it, today) }.toSortedMap().entries.take(count).map { (date, people) ->
            Group(date, java.time.temporal.ChronoUnit.DAYS.between(today, date).toInt(), people.sortedBy { it.name.lowercase() })
        }

    /** Month and day from a contact's date: "1990-10-05", "--10-05" (no year), or "19901005". */
    fun monthDay(s: String): Pair<Int, Int>? {
        val m = Regex("""(?:\d{4}|-)-?(\d{2})-?(\d{2})""").find(s.trim()) ?: return null
        val month = m.groupValues[1].toInt()
        val day = m.groupValues[2].toInt()
        return if (month in 1..12 && day in 1..31) month to day else null
    }

    /** "Priya", "Priya & Rahul", "Priya, Rahul & Sam". */
    fun names(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " & " + names.last()
    }

    /** "3 days to go", "Tomorrow", "Today". */
    fun countdown(daysAway: Int): String = when (daysAway) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> "$daysAway days to go"
    }

    /** What the day is: "Priya's birthday", "Priya & Rahul's birthdays", or a special day's own name. */
    fun occasion(people: List<Day>): String {
        val who = names(people.map { it.name })
        val kinds = people.map { it.kind }.distinct()
        if (kinds.size != 1 || kinds[0] == Day.Kind.SPECIAL) return who
        val what = if (kinds[0] == Day.Kind.BIRTHDAY) "birthday" else "anniversary"
        return "$who's $what" + if (people.size > 1) "s" else ""
    }
}
