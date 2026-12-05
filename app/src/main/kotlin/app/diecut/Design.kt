package app.diecut

import android.content.Context
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject

/** The four widgets in the picker, by size. A design has a layout for each size it fits. */
enum class SizeClass(val label: String, val cols: Int, val rows: Int, val w: Float, val h: Float) {
    SMALL("Small", 2, 2, 150f, 150f),
    WIDE("Wide", 4, 2, 300f, 150f),
    LARGE("Large", 4, 4, 300f, 300f),
    TALL("Tall", 2, 4, 150f, 300f),
}

/** What a piece shows. */
enum class PieceKind(val label: String) {
    PHOTO("Photo"),
    CLOCK("Clock"),
    DATE("Date"),
    DATES("Countdown"),
    APPS("Apps"),
    TEXT("Text"),
}

/**
 * A typeface for clocks and words. The system ones are named families; the
 * others are fonts in res/font, which a widget's clocks use from their own
 * layouts (see [WidgetDraw.clockLayout]).
 */
enum class Font(val label: String, private val family: String?, private val res: Int?) {
    SANS("Sans", "sans-serif", null),
    LIGHT("Light", "sans-serif-light", null),
    BOLD("Bold", "sans-serif-black", null),
    SERIF("Serif", "serif", null),
    CONDENSED("Condensed", "sans-serif-condensed", null),
    TYPEWRITER("Typewriter", null, R.font.courier_prime);

    fun typeface(ctx: Context): Typeface =
        res?.let { r -> runCatching { ctx.resources.getFont(r) }.getOrDefault(Typeface.MONOSPACE) }
            ?: Typeface.create(family, Typeface.NORMAL)
}

/** Which of the palette's colours a piece is printed in. */
enum class Role(val label: String) { INK("Ink"), SOFT("Soft"), ACCENT("Accent") }

enum class Align(val label: String) { START("Left"), CENTER("Centre"), END("Right") }

/**
 * A piece of paper on a card. It either [fill]s the card's window (a design
 * of one piece) or sits in a box given in fractions of the card, so a layout
 * fits any widget of its size class. It can be cut to a shape of its own.
 */
data class Piece(
    val id: String,
    val kind: PieceKind,
    val fill: Boolean = false,
    val x: Float = 0.1f,
    val y: Float = 0.1f,
    val w: Float = 0.8f,
    val h: Float = 0.8f,
    /** Degrees clockwise. Clocks and dates stay upright: the system draws them. */
    val rotation: Float = 0f,
    val cut: Shape? = null,
    val font: Font = Font.SANS,
    val color: Role = Role.INK,
    val align: Align = Align.CENTER,
    // A clock's settings.
    val analogue: Boolean = false,
    val showDate: Boolean = true,
    // An apps piece's settings.
    val labels: Boolean = false,
    val mono: Boolean = false,
    /** Grow the card with the apps, like a dock (one-piece designs). Resizing the widget turns it off. */
    val fit: Boolean = true,
    /** A date piece's pattern, as TextClock takes it. */
    val format: String = "EEE d MMM",
) {
    /** Turns with the card's rotation: the system draws clocks and dates upright. */
    val turns get() = kind != PieceKind.CLOCK && kind != PieceKind.DATE

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("kind", kind.name); put("fill", fill)
        put("x", x.toDouble()); put("y", y.toDouble()); put("w", w.toDouble()); put("h", h.toDouble())
        put("rotation", rotation.toDouble()); put("cut", cut?.name ?: "")
        put("font", font.name); put("color", color.name); put("align", align.name)
        put("analogue", analogue); put("showDate", showDate)
        put("labels", labels); put("mono", mono); put("fit", fit); put("format", format)
    }

    companion object {
        fun fromJson(o: JSONObject) = Piece(
            id = o.getString("id"),
            kind = PieceKind.valueOf(o.getString("kind")),
            fill = o.optBoolean("fill"),
            x = o.optDouble("x", 0.1).toFloat(),
            y = o.optDouble("y", 0.1).toFloat(),
            w = o.optDouble("w", 0.8).toFloat(),
            h = o.optDouble("h", 0.8).toFloat(),
            rotation = o.optDouble("rotation", 0.0).toFloat(),
            cut = o.optString("cut").takeIf { it.isNotEmpty() }?.let { runCatching { Shape.valueOf(it) }.getOrNull() },
            font = enumOr(o.optString("font"), Font.SANS),
            color = enumOr(o.optString("color"), Role.INK),
            align = enumOr(o.optString("align"), Align.CENTER),
            analogue = o.optBoolean("analogue"),
            showDate = o.optBoolean("showDate", true),
            labels = o.optBoolean("labels"),
            mono = o.optBoolean("mono"),
            fit = o.optBoolean("fit", true),
            format = o.optString("format", "EEE d MMM").ifEmpty { "EEE d MMM" },
        )
    }
}

/** The paper a design is cut from. */
data class Card(val shape: Shape, val palette: String)

/** A card and its pieces, laid out for each size class it fits. Shareable: it holds nothing of yours. */
data class Design(
    val id: String,
    val name: String,
    val set: String,
    val card: Card,
    val layouts: Map<SizeClass, List<Piece>>,
) {
    fun fits(c: SizeClass) = c in layouts

    /** The pieces for [c]; a design that has no layout for it lends its first. */
    fun pieces(c: SizeClass): List<Piece> = layouts[c] ?: layouts.values.firstOrNull().orEmpty()

    fun withPieces(c: SizeClass, pieces: List<Piece>) = copy(layouts = layouts + (c to pieces))

    /** Every piece of every layout changed by [f]. */
    fun mapPieces(f: (Piece) -> Piece) = copy(layouts = layouts.mapValues { (_, ps) -> ps.map(f) })

    /** The one piece that fills the card, when the layout for [c] is only that. */
    fun single(c: SizeClass): Piece? = pieces(c).singleOrNull()?.takeIf { it.fill }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("set", set)
        put("shape", card.shape.name); put("palette", card.palette)
        put("layouts", JSONObject().apply {
            for ((c, ps) in layouts) put(c.name, JSONArray().apply { ps.forEach { put(it.toJson()) } })
        })
    }

    companion object {
        fun fromJson(o: JSONObject): Design {
            val ls = o.getJSONObject("layouts")
            val layouts = SizeClass.entries.filter { ls.has(it.name) }.associateWith { c ->
                val a = ls.getJSONArray(c.name)
                List(a.length()) { Piece.fromJson(a.getJSONObject(it)) }
            }
            return Design(
                id = o.optString("id"),
                name = o.optString("name"),
                set = o.optString("set"),
                card = Card(enumOr(o.optString("shape"), Shape.STAMP), o.optString("palette", "paper")),
                layouts = layouts,
            )
        }
    }
}

/** What one piece of one widget holds: your photos, apps, dates and words. Never shared with a design. */
data class PieceContent(
    /** Picture file names in [Store.photoDir], copied in from the Photo Picker. */
    val photos: List<String> = emptyList(),
    val photoIndex: Int = 0,
    /** Minutes between photos; 0 changes only on a tap. */
    val turnMinutes: Int = 0,
    val lastTurn: Long = 0L,
    /** Flattened component names of the apps to open. */
    val apps: List<String> = emptyList(),
    /** Follow every date in the book, or only [dates] (their ids). */
    val allDates: Boolean = true,
    val dates: List<String> = emptyList(),
    val text: String = "",
) {
    fun currentPhoto(): String? = if (photos.isEmpty()) null else photos[photoIndex.mod(photos.size)]

    fun toJson(): JSONObject = JSONObject().apply {
        put("photos", JSONArray(photos)); put("photoIndex", photoIndex)
        put("turnMinutes", turnMinutes); put("lastTurn", lastTurn)
        put("apps", JSONArray(apps)); put("allDates", allDates); put("dates", JSONArray(dates))
        put("text", text)
    }

    companion object {
        fun fromJson(o: JSONObject) = PieceContent(
            photos = strings(o, "photos"),
            photoIndex = o.optInt("photoIndex"),
            turnMinutes = o.optInt("turnMinutes"),
            lastTurn = o.optLong("lastTurn"),
            apps = strings(o, "apps"),
            allDates = o.optBoolean("allDates", true),
            dates = strings(o, "dates"),
            text = o.optString("text"),
        )
    }
}

/** Everything one widget is: its own copy of a design, and what each piece holds. */
data class WidgetState(val design: Design, val content: Map<String, PieceContent> = emptyMap()) {
    fun of(piece: Piece): PieceContent = content[piece.id] ?: PieceContent()

    fun with(piece: Piece, c: PieceContent) = copy(content = content + (piece.id to c))

    /** The content of the first piece of [kind] in any layout. */
    fun first(kind: PieceKind): PieceContent? =
        design.layouts.values.flatten().firstOrNull { it.kind == kind }?.let { of(it) }

    fun allPhotos(): Set<String> = content.values.flatMap { it.photos }.toSet()

    fun toJson(): String = JSONObject().apply {
        put("v", 2)
        put("design", design.toJson())
        put("content", JSONObject().apply { for ((id, c) in content) put(id, c.toJson()) })
    }.toString()

    companion object {
        fun fromJson(s: String): WidgetState? = try {
            val o = JSONObject(s)
            if (o.optInt("v") >= 2) {
                val c = o.optJSONObject("content") ?: JSONObject()
                WidgetState(Design.fromJson(o.getJSONObject("design")), c.keys().asSequence().associateWith { PieceContent.fromJson(c.getJSONObject(it)) })
            } else {
                fromVersionOne(o)
            }
        } catch (e: Exception) {
            null
        }

        /**
         * A widget saved before designs: one content (photo, clock, apps or
         * dates) in one shape. It becomes a design of one piece filling the card.
         */
        private fun fromVersionOne(o: JSONObject): WidgetState {
            val kind = when (o.optString("content")) {
                "CLOCK" -> PieceKind.CLOCK
                "APPS" -> PieceKind.APPS
                "DATES" -> PieceKind.DATES
                else -> PieceKind.PHOTO
            }
            val clock = o.optString("clock")
            val piece = Piece(
                id = "p1", kind = kind, fill = true,
                analogue = clock == "ANALOGUE",
                font = when (clock) { "BOLD" -> Font.BOLD; "SERIF" -> Font.SERIF; "CONDENSED" -> Font.CONDENSED; else -> Font.LIGHT },
                showDate = o.optBoolean("showDate", true),
                labels = o.optBoolean("labels"),
                fit = o.optBoolean("fit", true),
                mono = o.optBoolean("mono"),
            )
            val design = Design(
                id = "mine", name = kind.label, set = "",
                card = Card(enumOr(o.optString("shape"), Shape.STAMP), o.optString("palette", "paper")),
                layouts = SizeClass.entries.associateWith { listOf(piece) },
            )
            return WidgetState(design, mapOf("p1" to PieceContent.fromJson(o)))
        }
    }
}

private fun strings(o: JSONObject, key: String): List<String> =
    o.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()

private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
    runCatching { enumValueOf<E>(name) }.getOrDefault(fallback)
