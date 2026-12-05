package app.diecut

import android.content.Context

/** A ready-made design, and what its pieces start with (the words on a note, say). */
class Template(val design: Design, val content: Map<String, PieceContent> = emptyMap())

/** The designs that come with the app, in sets. The gallery shows them; the editor's Layout step offers them. */
object Templates {
    val sets = listOf("Post office", "Darkroom", "Café", "Weekend", "Nothing")

    private fun everywhere(vararg pieces: Piece) = SizeClass.entries.associateWith { pieces.toList() }

    private fun one(id: String, name: String, set: String, shape: Shape, palette: String, piece: Piece) =
        Template(Design(id, name, set, Card(shape, palette), everywhere(piece.copy(id = "p1", fill = true))))

    private fun p(id: String, kind: PieceKind, x: Float, y: Float, w: Float, h: Float) = Piece(id, kind, x = x, y = y, w = w, h = h)

    private fun words(vararg pairs: Pair<String, String>) = pairs.associate { (id, text) -> id to PieceContent(text = text) }

    val all: List<Template> = listOf(
        // Post office
        one("stamp", "Stamp", "Post office", Shape.STAMP, "paper", Piece("p1", PieceKind.PHOTO)),
        Template(
            Design(
                "postcard", "Postcard", "Post office", Card(Shape.STAMP, "kraft"),
                mapOf(
                    SizeClass.WIDE to listOf(
                        p("p1", PieceKind.PHOTO, 0.07f, 0.12f, 0.44f, 0.76f).copy(rotation = -3f),
                        p("p2", PieceKind.CLOCK, 0.56f, 0.14f, 0.38f, 0.46f).copy(font = Font.SERIF, showDate = false),
                        p("p3", PieceKind.DATE, 0.56f, 0.6f, 0.38f, 0.2f).copy(font = Font.TYPEWRITER, color = Role.ACCENT),
                    ),
                    SizeClass.LARGE to listOf(
                        p("p1", PieceKind.PHOTO, 0.08f, 0.08f, 0.84f, 0.58f).copy(rotation = -2f),
                        p("p2", PieceKind.CLOCK, 0.08f, 0.7f, 0.5f, 0.22f).copy(font = Font.SERIF, showDate = false),
                        p("p3", PieceKind.DATE, 0.6f, 0.74f, 0.32f, 0.14f).copy(font = Font.TYPEWRITER, color = Role.ACCENT),
                    ),
                ),
            ),
        ),
        Template(
            Design(
                "note", "Note", "Post office", Card(Shape.STAMP, "paper"),
                mapOf(
                    SizeClass.SMALL to listOf(p("p1", PieceKind.TEXT, 0.1f, 0.1f, 0.8f, 0.8f).copy(font = Font.TYPEWRITER, align = Align.START)),
                    SizeClass.WIDE to listOf(p("p1", PieceKind.TEXT, 0.08f, 0.14f, 0.84f, 0.72f).copy(font = Font.TYPEWRITER, align = Align.START)),
                    SizeClass.TALL to listOf(p("p1", PieceKind.TEXT, 0.1f, 0.08f, 0.8f, 0.84f).copy(font = Font.TYPEWRITER, align = Align.START)),
                ),
            ),
            words("p1" to "Call mum on Sunday."),
        ),

        // Darkroom
        one("polaroid", "Polaroid", "Darkroom", Shape.POLAROID, "paper", Piece("p1", PieceKind.PHOTO)),
        Template(
            Design(
                "captioned", "Captioned", "Darkroom", Card(Shape.POLAROID, "paper"),
                listOf(SizeClass.SMALL, SizeClass.LARGE, SizeClass.TALL).associateWith {
                    listOf(
                        Piece("p1", PieceKind.PHOTO, fill = true),
                        p("p2", PieceKind.TEXT, 0.08f, 0.82f, 0.84f, 0.15f).copy(font = Font.TYPEWRITER),
                    )
                },
            ),
            words("p2" to "summer '26"),
        ),
        one("film", "Film strip", "Darkroom", Shape.FILM, "ink", Piece("p1", PieceKind.PHOTO)),
        one("frame", "Frame", "Darkroom", Shape.FRAME, "paper", Piece("p1", PieceKind.PHOTO)),

        // Café
        one("squircle-clock", "Squircle", "Café", Shape.SQUIRCLE, "sage", Piece("p1", PieceKind.CLOCK, font = Font.LIGHT)),
        one("ticket-dock", "Ticket dock", "Café", Shape.TICKET, "cream", Piece("p1", PieceKind.APPS)),
        Template(
            Design(
                "desk", "Desk", "Café", Card(Shape.SQUIRCLE, "cream"),
                mapOf(
                    SizeClass.WIDE to listOf(
                        p("p1", PieceKind.CLOCK, 0.06f, 0.12f, 0.46f, 0.76f).copy(font = Font.BOLD),
                        p("p2", PieceKind.DATES, 0.54f, 0.12f, 0.4f, 0.76f),
                    ),
                    SizeClass.LARGE to listOf(
                        p("p1", PieceKind.CLOCK, 0.1f, 0.08f, 0.8f, 0.4f).copy(font = Font.BOLD),
                        p("p2", PieceKind.DATES, 0.1f, 0.52f, 0.8f, 0.4f),
                    ),
                ),
            ),
        ),
        Template(
            Design(
                "cameo", "Cameo", "Café", Card(Shape.SCALLOP, "cream"),
                mapOf(
                    SizeClass.LARGE to listOf(
                        p("p1", PieceKind.PHOTO, 0.2f, 0.1f, 0.6f, 0.6f).copy(cut = Shape.CIRCLE),
                        p("p2", PieceKind.TEXT, 0.12f, 0.73f, 0.76f, 0.14f).copy(font = Font.SERIF),
                    ),
                    SizeClass.TALL to listOf(
                        p("p1", PieceKind.PHOTO, 0.12f, 0.12f, 0.76f, 0.5f).copy(cut = Shape.CIRCLE),
                        p("p2", PieceKind.TEXT, 0.12f, 0.68f, 0.76f, 0.16f).copy(font = Font.SERIF),
                    ),
                ),
            ),
            words("p2" to "Us"),
        ),

        // Weekend
        one("days-to-go", "Days to go", "Weekend", Shape.SCALLOP, "blush", Piece("p1", PieceKind.DATES)),
        one("arch-clock", "Arch", "Weekend", Shape.ARCH, "mustard", Piece("p1", PieceKind.CLOCK, font = Font.SERIF)),
        Template(
            Design(
                "day-ticket", "Day ticket", "Weekend", Card(Shape.TICKET, "mustard"),
                mapOf(
                    SizeClass.TALL to listOf(
                        p("p1", PieceKind.DATE, 0.18f, 0.08f, 0.64f, 0.1f).copy(font = Font.BOLD, format = "EEEE"),
                        p("p2", PieceKind.CLOCK, 0.18f, 0.2f, 0.64f, 0.34f).copy(analogue = true),
                        p("p3", PieceKind.DATES, 0.14f, 0.58f, 0.72f, 0.34f),
                    ),
                    SizeClass.WIDE to listOf(
                        p("p1", PieceKind.CLOCK, 0.12f, 0.12f, 0.3f, 0.76f).copy(analogue = true),
                        p("p2", PieceKind.DATES, 0.46f, 0.1f, 0.42f, 0.8f),
                    ),
                ),
            ),
        ),

        // Nothing
        one("round-clock", "Round clock", "Nothing", Shape.CIRCLE, "ink", Piece("p1", PieceKind.CLOCK, analogue = true)),
        Template(
            Design(
                "dot", "Dot", "Nothing", Card(Shape.SQUIRCLE, "ink"),
                mapOf(
                    SizeClass.WIDE to listOf(
                        p("p1", PieceKind.CLOCK, 0.06f, 0.14f, 0.56f, 0.72f).copy(font = Font.TYPEWRITER, showDate = false),
                        p("p2", PieceKind.DATE, 0.62f, 0.34f, 0.32f, 0.32f).copy(font = Font.TYPEWRITER, color = Role.ACCENT, format = "EEE d"),
                    ),
                    SizeClass.SMALL to listOf(
                        p("p1", PieceKind.CLOCK, 0.1f, 0.18f, 0.8f, 0.46f).copy(font = Font.TYPEWRITER, showDate = false),
                        p("p2", PieceKind.DATE, 0.1f, 0.64f, 0.8f, 0.16f).copy(font = Font.TYPEWRITER, color = Role.ACCENT),
                    ),
                ),
            ),
        ),
    )

    fun byId(id: String?): Template? = all.firstOrNull { it.design.id == id }

    fun forClass(c: SizeClass) = all.filter { it.design.fits(c) }

    /** What a widget of [c] starts as when nobody picks a design. */
    fun default(c: SizeClass): Template = byId(
        when (c) {
            SizeClass.SMALL -> "stamp"
            SizeClass.WIDE -> "ticket-dock"
            SizeClass.LARGE -> "polaroid"
            SizeClass.TALL -> "film"
        },
    )!!

    /** What the widget picker shows for [c]: a design that looks right with nothing of yours in it yet. */
    fun showcase(c: SizeClass): Template = byId(
        when (c) {
            SizeClass.SMALL -> "round-clock"
            SizeClass.WIDE -> "dot"
            SizeClass.LARGE -> "squircle-clock"
            SizeClass.TALL -> "arch-clock"
        },
    )!!

    /** A blank card in the current card's paper. */
    fun blank(card: Card) = Template(Design("blank", "Blank card", "", card, SizeClass.entries.associateWith { emptyList() }))

    /** A new widget's settings from [t]; an apps piece starts with four apps, so it looks like its picture. */
    fun state(ctx: Context, t: Template): WidgetState {
        var content = t.content
        val apps = t.design.layouts.values.flatten().filter { it.kind == PieceKind.APPS }.map { it.id }.distinct()
        if (apps.isNotEmpty()) {
            val suggested = Apps.suggested(ctx)
            for (id in apps) content = content + (id to (content[id] ?: PieceContent()).copy(apps = suggested))
        }
        return WidgetState(t.design, content)
    }

    /**
     * [s] laid out as [t] instead, keeping the card's paper if [keepCard] and
     * moving what each piece held to the new piece of the same kind.
     */
    fun relayout(s: WidgetState, t: Template, keepCard: Boolean): WidgetState {
        val old = s.design.layouts.values.flatten().distinctBy { it.id }
        val used = mutableSetOf<String>()
        val content = HashMap(t.content)
        for (piece in t.design.layouts.values.flatten().distinctBy { it.id }) {
            val from = old.firstOrNull { it.kind == piece.kind && it.id !in used && s.content[it.id] != null } ?: continue
            used += from.id
            val mine = s.content[from.id]!!
            // A template's words stay unless you wrote your own.
            content[piece.id] = if (piece.kind == PieceKind.TEXT && mine.text.isBlank()) content[piece.id] ?: mine else mine
        }
        val design = t.design.copy(id = "mine", card = if (keepCard) s.design.card else t.design.card)
        return WidgetState(design, content)
    }
}
