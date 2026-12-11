package app.diecut

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.LruCache
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin

/**
 * A finished design to start from: what Home shows. Each one is exactly the
 * widget it makes; tapping it opens Make it yours on that design, straight
 * into the one thing it still needs (photos, words, apps, dates).
 */
enum class Starter(
    val title: String,
    val blurb: String,
    val group: Group,
    val size: SizeClass,
    /** The design itself, empty of anyone's content. */
    val template: Widget,
) {
    PHOTO_STAMP("Photo stamp", "One photo, or a few", Group.PEOPLE, SizeClass.SMALL, Widget(Kind.PHOTO, shape = Shape.STAMP, palette = "paper")),
    POLAROID("Polaroid", "With a line of your own", Group.PEOPLE, SizeClass.SMALL, Widget(Kind.PHOTO, shape = Shape.POLAROID, palette = "paper")),
    PHOTO_STACK("Photo stack", "Swipe through a few", Group.PEOPLE, SizeClass.SMALL, Widget(Kind.PHOTO, shape = Shape.STAMP, palette = "paper", change = Change.SWIPE)),
    COLLAGE("Collage", "Photos scattered like prints", Group.PEOPLE, SizeClass.WIDE, Widget(Kind.COLLAGE, palette = "paper")),
    BIRTHDAY_TICKET("Birthday ticket", "Days to their day", Group.PEOPLE, SizeClass.WIDE, Widget(Kind.COUNTDOWN, shape = Shape.TICKET, palette = "mustard")),
    ARCH_PHOTO("Arch", "A photo in a window", Group.PEOPLE, SizeClass.SMALL, Widget(Kind.PHOTO, shape = Shape.ARCH, palette = "paper")),
    CLOCK_FACE("Clock face", "Hands, always right", Group.LOOKS, SizeClass.SMALL, Widget(Kind.CLOCK, shape = Shape.CIRCLE, palette = "ink", analogue = true)),
    DIGITAL_CLOCK("Digital clock", "The time and the date", Group.LOOKS, SizeClass.SMALL, Widget(Kind.CLOCK, shape = Shape.SQUIRCLE, palette = "sage", analogue = false)),
    TICKET_DOCK("Ticket dock", "Your apps, one tap away", Group.LOOKS, SizeClass.WIDE, Widget(Kind.APPS, shape = Shape.TICKET, palette = "cream")),
    NOTE_STAMP("Note", "A few words to keep", Group.LOOKS, SizeClass.SMALL, Widget(Kind.NOTE, shape = Shape.STAMP, palette = "cream"));

    enum class Group(val title: String) {
        PEOPLE("For the people you love"),
        LOOKS("For a home screen that looks good"),
    }

    /** The design as its tile shows it: sample photos, words and dates where yours will go. */
    fun showcase(apps: List<String>): Widget = when (template.kind) {
        Kind.PHOTO -> template.copy(sample = true, caption = if (template.shape == Shape.POLAROID) "Goa, '24" else "")
        Kind.COUNTDOWN -> template.copy(sample = true)
        Kind.NOTE -> template.copy(note = "Call Nani on Sunday.")
        Kind.APPS -> template.copy(apps = apps.take(4))
        Kind.CLOCK -> template
        Kind.COLLAGE -> template.copy(sample = true).withCards(
            listOf(
                Card("", Shape.STAMP, x = 0.24f, y = 0.47f, size = 0.62f, angle = -8f),
                Card("", Shape.POLAROID, x = 0.5f, y = 0.52f, size = 0.8f, angle = 5f),
                Card("", Shape.STAMP, x = 0.77f, y = 0.45f, size = 0.6f, angle = 9f),
            ),
        )
    }

    companion object {
        fun named(name: String?): Starter? = entries.firstOrNull { it.name == name }

        /** The starters that make a widget of [kind]: what the launcher's set-up offers. */
        fun of(kind: Kind): List<Starter> = entries.filter { it.template.kind == kind }
    }
}

/**
 * Stand-ins for what a person adds, so a finished design never shows empty:
 * painted pictures (an evening, a beach, a garden, with two people in each)
 * and a few dates. Only tiles and previews use them; nothing is saved.
 */
object Samples {
    const val PICTURES = 3

    private val cache = LruCache<String, Bitmap>(12)

    /** Sample picture [i] about [px] px on its long side. */
    fun picture(i: Int, px: Int): Bitmap {
        val v = i.mod(PICTURES)
        val size = px.coerceIn(48, 900)
        val key = "$v@$size"
        cache.get(key)?.let { return it }
        val w = size
        val h = size
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val sky = arrayOf(
            intArrayOf(0xFFF6C28B.toInt(), 0xFFEF8A6B.toInt(), 0xFF7D4B6E.toInt()),
            intArrayOf(0xFF9ED3F0.toInt(), 0xFF5EA7D6.toInt(), 0xFF2F6F9F.toInt()),
            intArrayOf(0xFFD9EEC2.toInt(), 0xFF9CC98A.toInt(), 0xFF4F7D4A.toInt()),
        )[v]
        val hill = intArrayOf(0xFF6D3A55.toInt(), 0xFF2C5F86.toInt(), 0xFF3F6B3A.toInt())[v]
        val ground = intArrayOf(0xFF3B2238.toInt(), 0xFF1D3B57.toInt(), 0xFF2B4A2A.toInt())[v]
        val sun = intArrayOf(0xFFFFE3A3.toInt(), 0xFFFFF6C9.toInt(), 0xFFFFFBE0.toInt())[v]
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), sky, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = sun
        c.drawCircle(w * 0.68f, h * if (v == 1) 0.30f else 0.44f, w * 0.13f, p)
        fun wave(base: Float, amp: Float, freq: Float, phase: Float, color: Int) {
            val path = Path().apply {
                moveTo(0f, h.toFloat())
                var x = 0f
                while (x <= w) {
                    lineTo(x, h * base - sin(x / w * freq + phase).toFloat() * h * amp)
                    x += w / 60f
                }
                lineTo(w.toFloat(), h.toFloat())
                close()
            }
            p.color = color
            c.drawPath(path, p)
        }
        wave(0.70f, 0.07f, PI.toFloat(), 0f, hill)
        wave(0.84f, 0.04f, 2.2f, 1.4f, ground)
        // Two people, side by side.
        p.color = ground
        fun person(cx: Float, top: Float, r: Float) {
            c.drawCircle(cx, top, r, p)
            c.drawPath(Path().apply {
                moveTo(cx - r * 1.6f, h * 0.88f)
                quadTo(cx - r * 1.4f, top + r * 1.3f, cx, top + r * 1.2f)
                quadTo(cx + r * 1.4f, top + r * 1.3f, cx + r * 1.6f, h * 0.88f)
                close()
            }, p)
        }
        person(w * 0.38f, h * 0.58f, w * 0.052f)
        person(w * 0.52f, h * 0.62f, w * 0.042f)
        cache.put(key, bmp)
        return bmp
    }

    /** A few dates for a sample countdown: Mum in three days, then two more. */
    fun days(today: LocalDate = LocalDate.now()): List<Day> {
        fun on(id: String, name: String, plus: Long, kind: Day.Kind = Day.Kind.BIRTHDAY): Day {
            val d = today.plusDays(plus)
            return Day(id = "sample-$id", name = name, month = d.monthValue, day = d.dayOfMonth, kind = kind)
        }
        return listOf(on("mum", "Mum", 3), on("riya", "Riya", 24), on("home", "Moving day", 61, Day.Kind.SPECIAL))
    }
}
