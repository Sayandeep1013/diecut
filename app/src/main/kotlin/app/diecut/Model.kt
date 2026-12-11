package app.diecut

import android.content.Context
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a widget shows. One thing per widget: the whole app is built around
 * picking one of these, then making it look right.
 */
enum class Kind(val label: String, val title: String, val blurb: String) {
    PHOTO("A photo", "Your photo", "One, or a few that change"),
    CLOCK("A clock", "Your clock", "Always the right time"),
    COUNTDOWN("A countdown", "Your countdown", "Days to a birthday"),
    NOTE("A note", "Your note", "A few words to remember"),
    APPS("Your favourite apps", "Your apps", "Up to six, one tap away"),
    COLLAGE("A collage", "Your collage", "A few photos, scattered");

    /** The shapes this kind looks right in, the first being its default. Every pair is designed and tested. */
    val looks: List<Shape>
        get() = when (this) {
            PHOTO -> listOf(Shape.STAMP, Shape.POLAROID, Shape.CIRCLE, Shape.ARCH, Shape.SCALLOP, Shape.FILM, Shape.FRAME, Shape.SQUIRCLE)
            CLOCK -> listOf(Shape.CIRCLE, Shape.SQUIRCLE, Shape.ARCH, Shape.TICKET, Shape.STAMP, Shape.SCALLOP)
            COUNTDOWN -> listOf(Shape.TICKET, Shape.SCALLOP, Shape.STAMP, Shape.CIRCLE, Shape.SQUIRCLE)
            NOTE -> listOf(Shape.STAMP, Shape.TICKET, Shape.POLAROID, Shape.SQUIRCLE)
            APPS -> listOf(Shape.TICKET, Shape.SQUIRCLE, Shape.FILM, Shape.STAMP)
            // Each card has its own look (Collage.SHAPES); the collage itself has none to choose.
            COLLAGE -> listOf(Shape.STAMP)
        }

    /** The colour a new widget of this kind starts in. */
    val palette: String
        get() = when (this) {
            PHOTO, NOTE, APPS, COLLAGE -> "paper"
            CLOCK -> "ink"
            COUNTDOWN -> "mustard"
        }

    /** The widget size (in the picker's terms) a new one is added at. People can resize it after. */
    val size: SizeClass
        get() = when (this) {
            PHOTO, CLOCK, NOTE -> SizeClass.SMALL
            COUNTDOWN, APPS, COLLAGE -> SizeClass.WIDE
        }
}

/** The four widgets in the system picker, by size. Any kind fits any size. */
enum class SizeClass(val label: String, val cols: Int, val rows: Int, val w: Float, val h: Float) {
    SMALL("Small", 2, 2, 150f, 150f),
    WIDE("Wide", 4, 2, 300f, 150f),
    LARGE("Large", 4, 4, 300f, 300f),
    TALL("Tall", 2, 4, 150f, 300f),
}

/**
 * How a photo widget with several photos moves on to the next: on a tap, by
 * swiping through a stack of cards, as a slideshow every few [seconds] (the
 * launcher turns the pages, so it costs no battery), or every hour or day.
 */
enum class Change(val label: String, val minutes: Int, val seconds: Int = 0) {
    TAP("Tap", 0),
    SWIPE("Swipe", 0),
    SECONDS_5("5 sec", 0, 5),
    SECONDS_30("30 sec", 0, 30),
    MINUTE("1 min", 0, 60),
    HOUR("Hourly", 60),
    DAY("Daily", 24 * 60);

    /** Shown as cards the launcher holds and turns itself: the stack, or the slideshow. */
    val cards: Boolean get() = this == SWIPE || seconds > 0
}

/**
 * A typeface for clocks and notes. Only system families: a launcher inflates
 * a widget's layouts where an app's own font files are not loaded, so live
 * clocks could not match. "serif-monospace" is Cutive Mono, in stock Android.
 */
enum class Font(val label: String, private val family: String) {
    SANS("Sans", "sans-serif"),
    LIGHT("Light", "sans-serif-light"),
    BOLD("Bold", "sans-serif-black"),
    SERIF("Serif", "serif"),
    CONDENSED("Condensed", "sans-serif-condensed"),
    TYPEWRITER("Typewriter", "serif-monospace");

    fun typeface(@Suppress("UNUSED_PARAMETER") ctx: Context): Typeface = Typeface.create(family, Typeface.NORMAL)
}

/**
 * Everything one widget is. Only the fields for its [kind] matter; the rest
 * keep their defaults, so switching kind in the editor and back loses nothing.
 */
data class Widget(
    val kind: Kind,
    /** Its look: one of [Kind.looks]. */
    val shape: Shape = kind.looks.first(),
    /** A [Palette] id. */
    val palette: String = kind.palette,
    val font: Font = defaultFont(kind),

    // Photo
    /** Picture file names in [Store.photoDir], copied in from the Photo Picker. */
    val photos: List<String> = emptyList(),
    val photoIndex: Int = 0,
    val change: Change = Change.DAY,
    val lastTurn: Long = 0L,
    /** Written on a polaroid's band; empty for none. */
    val caption: String = "",

    // Clock
    val analogue: Boolean = kind == Kind.CLOCK,
    val showDate: Boolean = true,

    // Note
    val note: String = "",

    // Apps: flattened component names, in order, at most [MAX_APPS].
    val apps: List<String> = emptyList(),
    val mono: Boolean = false,
    val labels: Boolean = false,

    // Countdown: every date in the book, or only [dates] (their ids).
    val allDates: Boolean = true,
    val dates: List<String> = emptyList(),

    // Collage: its cards, bottom first. [photos] always lists their pictures too, so keeping and pruning pictures needs nothing more.
    val cards: List<Card> = emptyList(),

    /** A showcase (a Home tile, a picker preview): sample pictures and dates stand in for yours. Never saved. */
    val sample: Boolean = false,
) {
    fun currentPhoto(): String? = if (photos.isEmpty()) null else photos[photoIndex.mod(photos.size)]

    /** Has what it needs to show something (otherwise it shows its "add" prompt). */
    val filled: Boolean
        get() = when (kind) {
            Kind.PHOTO -> photos.isNotEmpty()
            Kind.CLOCK -> true
            Kind.COUNTDOWN -> true
            Kind.NOTE -> note.isNotBlank()
            Kind.APPS -> apps.isNotEmpty()
            Kind.COLLAGE -> cards.isNotEmpty()
        }

    /** A collage with [c] as its cards, its pictures listed to match. */
    fun withCards(c: List<Card>): Widget = copy(cards = c, photos = c.map { it.photo })

    /** The same widget as another kind; a shape that kind does not use becomes its default. */
    fun asKind(k: Kind): Widget = copy(kind = k, shape = if (shape in k.looks) shape else k.looks.first())

    fun toJson(): String = JSONObject().apply {
        put("v", 3)
        put("kind", kind.name); put("shape", shape.name); put("palette", palette); put("font", font.name)
        put("photos", JSONArray(photos)); put("photoIndex", photoIndex); put("change", change.name); put("lastTurn", lastTurn)
        put("caption", caption)
        put("analogue", analogue); put("showDate", showDate)
        put("note", note)
        put("apps", JSONArray(apps)); put("mono", mono); put("labels", labels)
        put("allDates", allDates); put("dates", JSONArray(dates))
        put("cards", JSONArray(cards.map { it.toJson() }))
    }.toString()

    companion object {
        const val MAX_APPS = 6
        const val MAX_PHOTOS = 20

        fun defaultFont(kind: Kind) = when (kind) {
            Kind.NOTE -> Font.TYPEWRITER
            Kind.CLOCK -> Font.LIGHT
            else -> Font.SANS
        }

        /** Reads any saved widget: this version's, or the two before (designs of pieces, and the first). */
        fun fromJson(s: String): Widget? = try {
            val o = JSONObject(s)
            when {
                o.optInt("v") >= 3 -> read(o)
                o.optInt("v") == 2 -> fromDesign(o)
                else -> fromFirst(o)
            }
        } catch (e: Exception) {
            null
        }

        private fun read(o: JSONObject): Widget {
            val kind = enumOr(o.optString("kind"), Kind.PHOTO)
            val shape = enumOr(o.optString("shape"), kind.looks.first()).let { if (it in kind.looks) it else kind.looks.first() }
            return Widget(
                kind = kind,
                shape = shape,
                palette = o.optString("palette", kind.palette).ifEmpty { kind.palette },
                font = enumOr(o.optString("font"), defaultFont(kind)),
                photos = strings(o, "photos"),
                photoIndex = o.optInt("photoIndex"),
                change = enumOr(o.optString("change"), Change.DAY),
                lastTurn = o.optLong("lastTurn"),
                caption = o.optString("caption"),
                analogue = o.optBoolean("analogue", kind == Kind.CLOCK),
                showDate = o.optBoolean("showDate", true),
                note = o.optString("note"),
                apps = strings(o, "apps").take(MAX_APPS),
                mono = o.optBoolean("mono"),
                labels = o.optBoolean("labels"),
                allDates = o.optBoolean("allDates", true),
                dates = strings(o, "dates"),
                cards = o.optJSONArray("cards")?.let { a -> List(a.length()) { Card.fromJson(a.getJSONObject(it)) } }.orEmpty().take(Collage.MAX_CARDS),
            ).let { if (it.kind == Kind.COLLAGE) it.withCards(it.cards) else it }
        }

        /** Version 2: a card with pieces. Its main piece (the first that fills, else the first) becomes the widget. */
        private fun fromDesign(o: JSONObject): Widget {
            val d = o.getJSONObject("design")
            val layouts = d.getJSONObject("layouts")
            val first = layouts.keys().asSequence().firstOrNull()?.let { layouts.getJSONArray(it) } ?: JSONArray()
            val pieces = List(first.length()) { first.getJSONObject(it) }
            val main = pieces.firstOrNull { it.optBoolean("fill") } ?: pieces.firstOrNull() ?: JSONObject()
            val kind = when (main.optString("kind")) {
                "CLOCK", "DATE" -> Kind.CLOCK
                "DATES" -> Kind.COUNTDOWN
                "APPS" -> Kind.APPS
                "TEXT" -> Kind.NOTE
                else -> Kind.PHOTO
            }
            val c = o.optJSONObject("content")?.optJSONObject(main.optString("id")) ?: JSONObject()
            val shape = enumOr(d.optString("shape"), kind.looks.first()).let { if (it in kind.looks) it else kind.looks.first() }
            val minutes = c.optInt("turnMinutes")
            return Widget(
                kind = kind, shape = shape, palette = d.optString("palette", kind.palette).ifEmpty { kind.palette },
                font = enumOr(main.optString("font"), defaultFont(kind)),
                photos = strings(c, "photos"), photoIndex = c.optInt("photoIndex"),
                change = if (minutes == 0) Change.TAP else if (minutes <= 60) Change.HOUR else Change.DAY,
                lastTurn = c.optLong("lastTurn"),
                analogue = main.optBoolean("analogue"), showDate = main.optBoolean("showDate", true),
                note = c.optString("text"),
                apps = strings(c, "apps").take(MAX_APPS), mono = main.optBoolean("mono"), labels = main.optBoolean("labels"),
                allDates = c.optBoolean("allDates", true), dates = strings(c, "dates"),
            )
        }

        /** Version 1: one content in one shape, the fields flat. */
        private fun fromFirst(o: JSONObject): Widget {
            val kind = when (o.optString("content")) {
                "CLOCK" -> Kind.CLOCK
                "APPS" -> Kind.APPS
                "DATES" -> Kind.COUNTDOWN
                else -> Kind.PHOTO
            }
            val clock = o.optString("clock")
            val shape = enumOr(o.optString("shape"), kind.looks.first()).let { if (it in kind.looks) it else kind.looks.first() }
            val minutes = o.optInt("turnMinutes")
            return Widget(
                kind = kind, shape = shape, palette = o.optString("palette", kind.palette).ifEmpty { kind.palette },
                font = when (clock) { "BOLD" -> Font.BOLD; "SERIF" -> Font.SERIF; "CONDENSED" -> Font.CONDENSED; else -> defaultFont(kind) },
                photos = strings(o, "photos"), photoIndex = o.optInt("photoIndex"),
                change = if (minutes == 0) Change.TAP else if (minutes <= 60) Change.HOUR else Change.DAY,
                lastTurn = o.optLong("lastTurn"),
                analogue = clock == "ANALOGUE", showDate = o.optBoolean("showDate", true),
                apps = strings(o, "apps").take(MAX_APPS), mono = o.optBoolean("mono"), labels = o.optBoolean("labels"),
                allDates = o.optBoolean("allDates", true), dates = strings(o, "dates"),
            )
        }
    }
}

/**
 * Where the editor starts, so every "add" prompt leads straight to its action:
 * a widget's "Add a photo" opens the photo picker, "Add apps" the app list.
 */
enum class Start { NONE, PHOTOS, APPS, NOTE, DATES }

private fun strings(o: JSONObject, key: String): List<String> =
    o.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()

private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
    runCatching { enumValueOf<E>(name) }.getOrDefault(fallback)
