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

/**
 * Moving a piece in the editor, in fractions of the card. A piece's centre
 * and edges catch on the card's centre lines and on its margins.
 */
object Nudge {
    /** The lines a piece's centre and edges catch on. */
    val lines = floatArrayOf(0.06f, 0.5f, 0.94f)

    /** The line [v] is within [near] of, or null. */
    fun snap(v: Float, near: Float, targets: FloatArray = lines): Float? = targets.filter { abs(it - v) <= near }.minByOrNull { abs(it - v) }

    /**
     * A box ([x], [y], [w], [h]) moved by [dx], [dy] and scaled by [zoom]
     * about its centre, kept on the card and no smaller than [least].
     * Returns x, y, w, h, and the guide lines it caught on (NaN for none).
     */
    fun move(x: Float, y: Float, w: Float, h: Float, dx: Float, dy: Float, zoom: Float, near: Float = 0.02f, least: Float = 0.08f): FloatArray {
        val nw = (w * zoom).coerceIn(least, 1f)
        val nh = (h * zoom).coerceIn(least, 1f)
        var cx = x + w / 2 + dx
        var cy = y + h / 2 + dy
        var gx = Float.NaN
        var gy = Float.NaN
        snap(cx, near)?.let { cx = it; gx = it }
        if (gx.isNaN()) snap(cx - nw / 2, near)?.let { cx = it + nw / 2; gx = it }
        if (gx.isNaN()) snap(cx + nw / 2, near)?.let { cx = it - nw / 2; gx = it }
        snap(cy, near)?.let { cy = it; gy = it }
        if (gy.isNaN()) snap(cy - nh / 2, near)?.let { cy = it + nh / 2; gy = it }
        if (gy.isNaN()) snap(cy + nh / 2, near)?.let { cy = it - nh / 2; gy = it }
        val nx = (cx - nw / 2).coerceIn(0f, 1f - nw)
        val ny = (cy - nh / 2).coerceIn(0f, 1f - nh)
        return floatArrayOf(nx, ny, nw, nh, gx, gy)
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
    val kind: Kind = Kind.BIRTHDAY,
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
