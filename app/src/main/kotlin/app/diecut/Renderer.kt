package app.diecut

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.LruCache
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a tap on part of a widget does. */
sealed interface Act {
    /** Open an app (an apps widget's icon). */
    data class App(val component: String) : Act
    /** Show the next photo. */
    data object Next : Act
    data object Alarms : Act
    /** Open Diecut on this widget, at [start] (the photo picker, the app list...). */
    data class Editor(val start: Start) : Act
    /** Someone's day: the celebration. */
    data object Celebrate : Act
}

/** Part of the face that does something when tapped, in dp; [label] is what TalkBack says. */
class Tap(val rect: RectF, val act: Act, val label: String)

/**
 * A clock or date the system keeps current, laid over the face: where it
 * sits (dp), in which font and colour, and how big its type is.
 */
class Live(
    val rect: RectF,
    val font: Font,
    val analogue: Boolean,
    val showTime: Boolean,
    val showDate: Boolean,
    val timeSize: Float,
    val dateSize: Float,
    val color: Int,
    val format: String,
)

/** A drawn widget: the picture, and what the RemoteViews lay over it ([party]: confetti, it is someone's day). */
class Face(val bitmap: Bitmap, val u: Float, val taps: List<Tap>, val lives: List<Live>, val party: Boolean, val act: Act)

/**
 * Draws a widget's face: the card is one bitmap, the shape cut to fill the
 * whole widget, and the wallpaper shows through wherever it cuts in. The
 * widget's one thing goes in the card's window. The app's previews use the
 * same code, with the clocks drawn into the picture instead of laid over it.
 */
object Renderer {

    /** Most pixels a face may have: RemoteViews bitmaps go over IPC, and big ones fail silently. */
    const val MAX_PIXELS = 1_200_000f

    /** Most pixels per dp a face is drawn at: sharper is not worth the bytes. */
    const val MOST_SCALE = 2.5f

    /**
     * [w] as a [wDp] x [hDp] dp face at [u] px a dp. With [preview] the
     * clocks are drawn into the picture (the app's previews); otherwise they
     * are left for the RemoteViews to lay over it, live.
     */
    fun render(ctx: Context, w: Widget, wDp: Float, hDp: Float, u: Float, preview: Boolean): Face {
        val bmp = Bitmap.createBitmap(max(1, (wDp * u).roundToInt()), max(1, (hDp * u).roundToInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(u, u)
        val pal = Palettes.resolve(ctx, w.palette)
        // Pictures that are gone (not restored onto a new phone, say) are passed over.
        val shown = Photos.present(ctx, w)
        if (shown.kind == Kind.COLLAGE) {
            // No paper of its own: the cards lie straight on the wallpaper.
            if (shown.cards.isEmpty()) {
                val r = RectF(wDp * 0.3f, hDp * 0.14f, wDp * 0.7f, hDp * 0.86f)
                c.drawRoundRect(r, 6f, 6f, fill(mix(pal.paper, pal.ink, 0.06f)))
                prompt(c, ctx.getString(R.string.common_add_photos), r, pal.ink)
            } else {
                Collage.draw(ctx, c, shown, wDp, hDp, u)
            }
            return Face(bmp, u, emptyList(), emptyList(), false, Taps.face(shown, shown.cards.size, 0, false))
        }
        // The swipe stack in the app's previews: the cards behind peek out above, as the launcher shows them.
        if (preview && shown.kind == Kind.PHOTO && shown.change == Change.SWIPE && (shown.photos.size >= 2 || shown.sample)) {
            stacked(ctx, c, shown, wDp, hDp, u)
            return Face(bmp, u, emptyList(), emptyList(), false, Act.Editor(Start.NONE))
        }
        val cut = shown.shape.cut(wDp, hDp, cells(shown, wDp, hDp))
        c.drawPath(cut.outline, fill(pal.paper))
        cut.band?.let { c.drawPath(it, fill(pal.ink)) }
        // A film's clock, countdown or note sits in its middle frame.
        val middle = cut.frames?.let { it[it.size / 2] } ?: cut.safe
        val taps = mutableListOf<Tap>()
        val lives = mutableListOf<Live>()
        var party = false
        when (shown.kind) {
            Kind.PHOTO -> {
                photo(ctx, c, shown, cut, u, pal)
                if (shown.shape == Shape.POLAROID && shown.caption.isNotBlank()) caption(c, shown.caption.trim(), cut, hDp, pal)
            }
            Kind.CLOCK -> {
                ground(c, cut, pal)
                // Drawn into a preview, a clock is not also laid over it live.
                val live = clock(ctx, c, shown, middle, pal, preview)
                if (!preview) lives += live
            }
            Kind.COUNTDOWN -> {
                ground(c, cut, pal)
                party = dates(ctx, c, shown, middle, pal)
            }
            Kind.NOTE -> {
                ground(c, cut, pal)
                words(ctx, c, shown, middle, pal)
            }
            Kind.APPS -> {
                // Plain paper under the icons (a film still has its frames).
                if (cut.frames != null) ground(c, cut, pal)
                taps += apps(ctx, c, shown, cut, u, pal)
            }
            Kind.COLLAGE -> {}
        }
        return Face(bmp, u, taps, lives, party, Taps.face(shown, shown.photos.size, taps.size, party))
    }

    /** A stack of [w]'s photos: the current one in front, the next two smaller and higher behind it. */
    private fun stacked(ctx: Context, c: Canvas, w: Widget, wDp: Float, hDp: Float, u: Float) {
        val cw = wDp * 0.86f
        val ch = hDp * 0.84f
        val top = hDp - ch - 2f
        val count = if (w.sample) 3 else min(3, w.photos.size)
        val dim = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(0.82f, 0.82f, 0.82f, 1f) }) }
        val plain = Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in count - 1 downTo 0) {
            val k = 1f - 0.07f * i
            val card = w.copy(change = Change.TAP, photoIndex = (w.photoIndex + i).mod(max(1, if (w.sample) 3 else w.photos.size)))
            val face = render(ctx, card, cw, ch, u, preview = true).bitmap
            val dst = RectF((wDp - cw * k) / 2, top - i * hDp * 0.05f, (wDp + cw * k) / 2, top - i * hDp * 0.05f + ch * k)
            c.drawBitmap(face, null, dst, if (i == 0) plain else dim)
        }
    }

    /** [w]'s face drawn with its clocks in it: the app's previews. */
    fun picture(ctx: Context, w: Widget, wDp: Float, hDp: Float, u: Float): Bitmap = render(ctx, w, wDp, hDp, u, preview = true).bitmap

    /** How many frames a film of [wDp] x [hDp] has: one per app, or as many photos as fill it. */
    private fun cells(w: Widget, wDp: Float, hDp: Float): Int {
        if (w.shape != Shape.FILM) return 1
        return when (w.kind) {
            Kind.APPS -> max(1, min(w.apps.size, Widget.MAX_APPS))
            Kind.PHOTO -> Shape.filmFits(max(wDp, hDp), min(wDp, hDp), 1.3f)
            else -> Shape.filmFits(max(wDp, hDp), min(wDp, hDp), 1f)
        }
    }

    private fun labelSize(w: Float, h: Float) = (min(w, h) * 0.075f).coerceIn(8f, 12f)

    /** A small picture of [shape] for the editor's shape rows. */
    fun thumb(ctx: Context, shape: Shape, palette: String, w: Float, h: Float, u: Float): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, (w * u).roundToInt()), max(1, (h * u).roundToInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(u, u)
        val pal = Palettes.resolve(ctx, palette)
        val cut = shape.cut(w, h, if (shape == Shape.FILM) Shape.filmFits(max(w, h), min(w, h), 1f) else 1)
        c.drawPath(cut.outline, fill(pal.paper))
        cut.band?.let { c.drawPath(it, fill(pal.ink)) }
        c.drawPath(cut.window, fill(mix(pal.paper, pal.ink, 0.22f)))
        return bmp
    }

    // ------------------------------------------------------------- what a widget shows

    private fun photo(ctx: Context, c: Canvas, w: Widget, cut: Cut, u: Float, pal: Palette) {
        if (w.photos.isEmpty() && w.sample) {
            // A showcase: painted stand-ins where the person's photos will go.
            val frames = cut.frames
            if (frames == null) {
                val win = cut.windowRect
                crop(c, Samples.picture(w.photoIndex, (max(win.width(), win.height()) * u).roundToInt()), win, cut.window, pal)
            } else {
                for ((i, f) in frames.withIndex()) {
                    crop(c, Samples.picture(i, (max(f.width(), f.height()) * u).roundToInt()), f, Path().apply { addRoundRect(f, 2f, 2f, Path.Direction.CW) }, pal)
                }
            }
            return
        }
        if (w.photos.isEmpty()) {
            c.drawPath(cut.window, fill(mix(pal.paper, pal.ink, 0.1f)))
            prompt(c, ctx.getString(R.string.common_add_a_photo), cut.safe, pal.ink)
            return
        }
        val frames = cut.frames
        if (frames == null) {
            val win = cut.windowRect
            val name = w.currentPhoto() ?: return
            val pic = load(File(Store.photoDir(ctx), name), (max(win.width(), win.height()) * u).roundToInt())
            crop(c, pic, win, cut.window, pal)
            return
        }
        // A film: the photos one after another along it, starting with the current one.
        val cache = HashMap<String, Bitmap?>()
        for ((i, f) in frames.withIndex()) {
            val name = w.photos[(w.photoIndex + i).mod(w.photos.size)]
            val pic = cache.getOrPut(name) { load(File(Store.photoDir(ctx), name), (max(f.width(), f.height()) * u).roundToInt()) }
            crop(c, pic, f, Path().apply { addRoundRect(f, 2f, 2f, Path.Direction.CW) }, pal)
        }
    }

    /** A polaroid's caption, centred on the band under its picture. */
    private fun caption(c: Canvas, text: String, cut: Cut, hDp: Float, pal: Palette) {
        val win = cut.windowRect
        val band = RectF(win.left, win.bottom, win.right, hDp)
        if (band.height() < 4f || band.width() < 4f) return
        val face = Typeface.create("sans-serif", Typeface.NORMAL)
        val most = min(band.height() * 0.42f, 18f)
        val size = fitSize(text, face, band.width() * 0.9f).coerceIn(min(most, 9f), most)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = pal.ink; typeface = face; textAlign = Paint.Align.CENTER }
        val shown = TextUtils.ellipsize(text, p, band.width() * 0.92f, TextUtils.TruncateAt.END).toString()
        val fm = p.fontMetrics
        c.drawText(shown, band.centerX(), band.centerY() - (fm.ascent + fm.descent) / 2, p)
    }

    /** [pic] cropped to fill [win], centred, inside [clip]. */
    private fun crop(c: Canvas, pic: Bitmap?, win: RectF, clip: Path, pal: Palette) {
        if (pic == null) {
            c.drawPath(clip, fill(mix(pal.paper, pal.ink, 0.1f)))
            return
        }
        val k = max(win.width() / pic.width, win.height() / pic.height)
        val m = Matrix().apply {
            setScale(k, k)
            postTranslate(win.centerX() - pic.width * k / 2, win.centerY() - pic.height * k / 2)
        }
        c.drawPath(clip, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        })
    }

    /** Pictures already decoded, so the editor's previews don't decode a photo on every change. */
    private val decoded = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** A picture decoded at about [size] px on its short side (saved upright when it was copied in). */
    fun load(f: File, size: Int): Bitmap? = try {
        if (!f.isFile) null else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            var sample = 1
            while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
            val key = "${f.path}@$sample"
            decoded.get(key) ?: BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })?.also { decoded.put(key, it) }
        }
    } catch (e: Exception) {
        null
    }

    /** A clock in [safe]: digital, or analogue with its ticks on the face and the hands laid over it. */
    private fun clock(ctx: Context, c: Canvas, w: Widget, safe: RectF, pal: Palette, preview: Boolean): Live =
        if (w.analogue) analogue(c, w, safe, pal.ink, preview) else digital(ctx, c, w, safe, pal.ink, preview)

    private fun digital(ctx: Context, c: Canvas, w: Widget, safe: RectF, ink: Int, preview: Boolean): Live {
        val face = w.font.typeface(ctx)
        val probe = Paint().apply { typeface = face; textSize = 100f }
        val perSize = probe.measureText("00:00") / 100f
        var size = safe.width() * 0.9f / perSize
        size = min(size, safe.height() * if (w.showDate) 0.5f else 0.64f)
        val dateSize = if (w.showDate) max(8f, size * 0.2f) else 0f
        if (preview) {
            val time = DateFormat.format(if (DateFormat.is24HourFormat(ctx)) "H:mm" else "h:mm", Date()).toString()
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; color = ink; textAlign = Paint.Align.CENTER }
            val dp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = dateSize; color = ink; textAlign = Paint.Align.CENTER }
            val tfm = tp.fontMetrics
            val dfm = dp.fontMetrics
            val th = tfm.descent - tfm.ascent
            val dh = if (w.showDate) dfm.descent - dfm.ascent else 0f
            val top = safe.centerY() - (th + dh) / 2
            c.drawText(time, safe.centerX(), top - tfm.ascent, tp)
            if (w.showDate) c.drawText(DateFormat.format("EEE d MMM", Date()).toString(), safe.centerX(), top + th - dfm.ascent, dp)
        }
        return Live(RectF(safe), w.font, false, true, w.showDate, size, dateSize, ink, "EEE d MMM")
    }

    private fun analogue(c: Canvas, w: Widget, safe: RectF, ink: Int, preview: Boolean): Live {
        val side = min(safe.width(), safe.height())
        val box = RectF(safe.centerX() - side / 2, safe.centerY() - side / 2, safe.centerX() + side / 2, safe.centerY() + side / 2)
        val r = side / 2
        val cx = box.centerX()
        val cy = box.centerY()
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        for (i in 0 until 12) {
            val a = Math.PI * 2 * i / 12
            val major = i % 3 == 0
            tick.strokeWidth = r * if (major) 0.045f else 0.025f
            tick.alpha = if (major) 255 else 150
            val r0 = r * if (major) 0.8f else 0.86f
            val r1 = r * 0.94f
            c.drawLine(cx + r0 * sin(a).toFloat(), cy - r0 * cos(a).toFloat(), cx + r1 * sin(a).toFloat(), cy - r1 * cos(a).toFloat(), tick)
        }
        if (preview) {
            val now = Calendar.getInstance()
            val minutes = now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f
            val hours = now.get(Calendar.HOUR) + minutes / 60f
            hand(c, cx, cy, r, hours * 30f, Hand.HOUR, ink)
            hand(c, cx, cy, r, minutes * 6f, Hand.MINUTE, ink)
        }
        return Live(box, w.font, true, false, false, 0f, 0f, ink, "")
    }

    enum class Hand(val length: Float, val width: Float) { HOUR(0.5f, 0.075f), MINUTE(0.74f, 0.05f) }

    /** One clock hand at [degrees] from twelve, the minute hand with the centre cap. */
    fun hand(c: Canvas, cx: Float, cy: Float, r: Float, degrees: Float, hand: Hand, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = r * hand.width; strokeCap = Paint.Cap.ROUND }
        c.save()
        c.rotate(degrees, cx, cy)
        c.drawLine(cx, cy + r * 0.08f, cx, cy - r * hand.length, p)
        if (hand == Hand.MINUTE) c.drawCircle(cx, cy, r * 0.07f, p)
        c.restore()
    }

    /**
     * A hand as the AnalogClock wants it: as big as the clock, pointing at
     * twelve from the centre, at [u] px a dp (its density says so, so the
     * launcher shows it at exactly [side] dp).
     */
    fun handBitmap(side: Float, u: Float, hand: Hand, color: Int): Bitmap {
        val px = max(1, (side * u).roundToInt())
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(u, u)
        hand(c, side / 2, side / 2, side / 2, 0f, hand, color)
        bmp.density = (u * 160).toInt()
        return bmp
    }

    /** A clear dial: it only sets the clock's size, so its density makes it [side] dp from a few pixels. */
    fun dialBitmap(side: Float): Bitmap {
        val px = 64
        return Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).apply { density = max(1, (px * 160 / side).toInt()) }
    }

    /** The apps' icons (at most [Widget.MAX_APPS]), each its own tap; "Add apps" when there are none. */
    private fun apps(ctx: Context, c: Canvas, w: Widget, cut: Cut, u: Float, pal: Palette): List<Tap> {
        val safe = cut.safe
        val pm = ctx.packageManager
        val entries = w.apps.take(Widget.MAX_APPS).mapNotNull { flat ->
            val cn = ComponentName.unflattenFromString(flat) ?: return@mapNotNull null
            val info = try { pm.getActivityInfo(cn, 0) } catch (e: Exception) { return@mapNotNull null }
            Triple(flat, info.loadIcon(pm), info.loadLabel(pm).toString())
        }
        if (entries.isEmpty()) {
            prompt(c, ctx.getString(R.string.common_add_apps), safe, pal.ink)
            return emptyList()
        }
        val frames = cut.frames
        val labelSize = if (!w.labels) 0f else if (frames != null) labelSize(frames[0].width(), frames[0].height()) * 0.85f else labelSize(safe.width(), safe.height())
        val labelH = if (w.labels) labelSize * 1.6f else 0f
        val fit = Grid.fit(entries.size, safe.width(), safe.height(), labelH)
        val lp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = labelSize; color = pal.ink; textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        // A film has a frame for each app (centred along it when there are spare
        // frames); otherwise a grid, its last row centred when it is short.
        val first = if (frames != null) (frames.size - entries.size).coerceAtLeast(0) / 2 else 0
        val taps = mutableListOf<Tap>()
        for ((i, e) in entries.withIndex()) {
            val cell = if (frames != null) {
                frames.getOrNull(first + i) ?: break
            } else {
                val row = i / fit.cols
                val inRow = if (row == fit.rows - 1) entries.size - row * fit.cols else fit.cols
                val col = i % fit.cols
                val rowLeft = safe.left + (safe.width() - inRow * fit.cellW) / 2
                RectF(rowLeft + col * fit.cellW, safe.top + row * fit.cellH, rowLeft + (col + 1) * fit.cellW, safe.top + (row + 1) * fit.cellH)
            }
            val iconSize = if (frames != null) min(72f, min(cell.width(), cell.height() - labelH) * 0.74f) else fit.icon
            val block = iconSize + labelH
            val top = cell.centerY() - block / 2
            val icon = RectF(cell.centerX() - iconSize / 2, top, cell.centerX() + iconSize / 2, top + iconSize)
            // Icons are drawn at full resolution, not through the dp scale.
            c.save()
            c.scale(1 / u, 1 / u)
            val px = Rect((icon.left * u).roundToInt(), (icon.top * u).roundToInt(), (icon.right * u).roundToInt(), (icon.bottom * u).roundToInt())
            if (w.mono) mono(c, e.second, px, pal) else e.second.apply { bounds = px }.draw(c)
            c.restore()
            if (w.labels) {
                val shown = TextUtils.ellipsize(e.third, lp, cell.width() * 0.94f, TextUtils.TruncateAt.END).toString()
                c.drawText(shown, cell.centerX(), icon.bottom + labelSize * 1.25f, lp)
            }
            taps += Tap(cell, Act.App(e.first), e.third)
        }
        return taps
    }

    /** The note's words in [box], wrapped from the start and as big as fits; "Write a note" when there are none. */
    private fun words(ctx: Context, c: Canvas, w: Widget, box: RectF, pal: Palette) {
        // A margin inside the window, so words never touch its frame.
        val m = min(box.width(), box.height()) * 0.08f
        val r = RectF(box.left + m, box.top + m, box.right - m, box.bottom - m)
        val text = w.note.trim()
        if (text.isEmpty()) {
            prompt(c, ctx.getString(R.string.common_write_note), r, pal.ink)
            return
        }
        val face = w.font.typeface(ctx)
        val align = Layout.Alignment.ALIGN_NORMAL
        val width = max(1, r.width().toInt())
        val longest = text.split(Regex("\\s+"))
        fun paint(size: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face; color = pal.ink }
        fun lay(size: Float) = StaticLayout.Builder.obtain(text, 0, text.length, paint(size), width)
            .setAlignment(align).setIncludePad(false).build()
        fun fits(size: Float): Boolean {
            val p = paint(size)
            return lay(size).height <= r.height() && longest.all { p.measureText(it) <= r.width() }
        }
        // The biggest size that fits, found by halving.
        var lo = 4f
        var hi = min(r.height(), 120f)
        repeat(14) {
            val mid = (lo + hi) / 2
            if (fits(mid)) lo = mid else hi = mid
        }
        val l = lay(lo)
        c.save()
        c.translate(r.left, r.centerY() - l.height / 2f)
        l.draw(c)
        c.restore()
    }

    private class Line(val text: String, val size: Float, val face: Typeface, val color: Int, val lines: Int = 1)

    /**
     * The next date and how far off it is. Tall boxes list the ones after
     * it; wide ones put the count on the left. On the day it says so, with
     * any message saved for it. Returns whether today is someone's day.
     */
    private fun dates(ctx: Context, c: Canvas, w: Widget, safe: RectF, pal: Palette): Boolean {
        val groups = Upcoming.groups(DayBook.forWidget(ctx, w), LocalDate.now(), 4)
        if (groups.isEmpty()) {
            prompt(c, ctx.getString(R.string.widget_prompt_add_birthday), safe, pal.ink)
            return false
        }
        val g = groups[0]
        val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val italic = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val soft = pal.soft
        val big = when (g.daysAway) { 0 -> ctx.getString(R.string.widget_today); 1 -> ctx.getString(R.string.widget_tomorrow); else -> "${g.daysAway}" }
        val under = if (g.daysAway > 1) ctx.getString(R.string.widget_days_to_go) else ""
        val note = if (g.daysAway == 0) g.people.map { it.message.trim() }.filter { it.isNotEmpty() }.joinToString("\n") else ""
        val date = g.date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
        val word = g.daysAway <= 1
        if (safe.width() >= safe.height() * 1.8f) {
            // Wide: the count on the left, what and when on the right.
            val left = RectF(safe.left, safe.top, safe.left + min(safe.height() * 1.15f, safe.width() * 0.38f), safe.bottom)
            val bigSize = min(fitSize(big, light, left.width() * 0.9f), safe.height() * if (word) 0.32f else 0.62f)
            val small = (safe.height() * 0.13f).coerceIn(8f, 13f)
            stack(c, left, listOf(Line(big, bigSize, light, pal.accent), Line(under, small, medium, soft)), Layout.Alignment.ALIGN_CENTER)
            val right = RectF(left.right + safe.height() * 0.12f, safe.top, safe.right, safe.bottom)
            val after = groups.getOrNull(1)
            val next = after?.let { ctx.getString(R.string.widget_then, Upcoming.names(it.people.map { p -> p.name }), away(ctx, it.daysAway)) }
            stack(c, right, listOfNotNull(
                Line(Upcoming.occasion(g.people), small * 1.3f, medium, pal.ink, 2),
                Line(date, small, Typeface.DEFAULT, soft),
                if (note.isNotEmpty()) Line(note, small * 1.05f, italic, pal.ink, 2) else null,
                if (note.isEmpty() && next != null && safe.height() >= 90) Line(next, small * 0.95f, Typeface.DEFAULT, soft) else null,
            ), Layout.Alignment.ALIGN_NORMAL)
            return g.daysAway == 0
        }
        // Stacked; a tall box lists the dates after it along the foot.
        val small = (min(safe.width(), safe.height()) * 0.075f).coerceIn(8.5f, 14f)
        val rest = if (safe.height() >= 190f) groups.drop(1).take(3) else emptyList()
        val rowH = small * 2f
        val main = RectF(safe.left, safe.top, safe.right, safe.bottom - rest.size * rowH - if (rest.isEmpty()) 0f else small)
        val bigSize = min(fitSize(big, light, main.width() * if (word) 0.86f else 0.7f), main.height() * if (word) 0.26f else 0.42f)
        stack(c, main, listOf(
            Line(big, bigSize, light, pal.accent),
            Line(under, small, medium, soft),
            Line(Upcoming.occasion(g.people), small * 1.3f, medium, pal.ink, 2),
            Line(date, small, Typeface.DEFAULT, soft),
            Line(note, small * 1.05f, italic, pal.ink, 3),
        ), Layout.Alignment.ALIGN_CENTER)
        if (rest.isNotEmpty()) {
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.ink; alpha = 50; strokeWidth = 1f }
            var y = main.bottom + small * 0.5f
            c.drawLine(safe.left + small, y, safe.right - small, y, pen)
            for (r in rest) {
                val whenText = away(ctx, r.daysAway)
                val row = RectF(safe.left + small, y, safe.right - small, y + rowH)
                val whenW = TextPaint().apply { textSize = small; typeface = Typeface.DEFAULT }.measureText(whenText) + small
                stack(c, RectF(row.left, row.top, row.right - whenW, row.bottom), listOf(Line(Upcoming.names(r.people.map { it.name }), small, medium, pal.ink)), Layout.Alignment.ALIGN_NORMAL)
                stack(c, RectF(row.right - whenW, row.top, row.right, row.bottom), listOf(Line(whenText, small, Typeface.DEFAULT, soft)), Layout.Alignment.ALIGN_OPPOSITE)
                y += rowH
            }
        }
        return g.daysAway == 0
    }

    private fun away(ctx: Context, days: Int) = if (days == 1) ctx.getString(R.string.widget_tomorrow_lower) else ctx.getString(R.string.widget_days_away, days)

    /** The size [s] would be in [face] to be [width] wide. */
    private fun fitSize(s: String, face: Typeface, width: Float): Float {
        val w = TextPaint().apply { textSize = 100f; typeface = face }.measureText(s)
        return if (w <= 0f) 12f else 100f * width / w
    }

    /** [lines] one under another, centred down [r] (smaller all round if they would not fit). */
    private fun stack(c: Canvas, r: RectF, lines: List<Line>, align: Layout.Alignment) {
        val shown = lines.filter { it.text.isNotEmpty() }
        if (shown.isEmpty() || r.width() < 1f) return
        fun layouts(k: Float) = shown.map { l ->
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = l.size * k; typeface = l.face; color = l.color }
            StaticLayout.Builder.obtain(l.text, 0, l.text.length, tp, r.width().toInt())
                .setAlignment(align).setMaxLines(l.lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        }
        val gap = shown.minOf { it.size } * 0.3f
        var k = 1f
        var ls = layouts(k)
        var total = ls.sumOf { it.height } + gap * (ls.size - 1)
        if (total > r.height()) {
            k = r.height() / total
            ls = layouts(k)
            total = ls.sumOf { it.height } + gap * k * (ls.size - 1)
        }
        var y = r.centerY() - total / 2
        for (l in ls) {
            c.save()
            c.translate(r.left, y)
            l.draw(c)
            c.restore()
            y += l.height + gap * k
        }
    }

    /**
     * An app icon in one colour, like Android's themed icons: the app's own
     * monochrome glyph in ink on a soft disc, or (an app without one) its
     * icon in greys.
     */
    private fun mono(c: Canvas, icon: Drawable, px: Rect, pal: Palette) {
        val glyph = if (Build.VERSION.SDK_INT >= 33) (icon as? AdaptiveIconDrawable)?.monochrome else null
        if (glyph != null) {
            c.drawCircle(px.exactCenterX(), px.exactCenterY(), px.width() / 2f, fill(mix(pal.paper, pal.ink, 0.12f)))
            glyph.mutate().apply { bounds = px; setTint(pal.ink) }.draw(c)
            return
        }
        val grey = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
        c.saveLayer(RectF(px), grey)
        icon.bounds = px
        icon.draw(c)
        c.restore()
    }

    // ------------------------------------------------------------- helpers

    /** Under a clock or apps: a film's frames a shade lighter, any other window a hairline. */
    private fun ground(c: Canvas, cut: Cut, pal: Palette) {
        if (cut.frames != null) {
            c.drawPath(cut.window, fill(mix(pal.paper, pal.ink, 0.13f)))
            return
        }
        c.drawPath(cut.window, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1f; color = pal.ink; alpha = 46
        })
    }

    /**
     * What an empty widget needs, as a button: a ringed plus over the words
     * ("Add a photo"), centred in [r]. The words alone where it is too low for both.
     */
    private fun prompt(c: Canvas, s: String, r: RectF, color: Int) {
        if (r.width() < 4f || r.height() < 4f) return
        val face = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val size = min(14f, fitSize(s, face, r.width() * 0.84f)).coerceAtLeast(7f)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = face; textAlign = Paint.Align.CENTER }
        val shown = TextUtils.ellipsize(s, p, r.width() * 0.95f, TextUtils.TruncateAt.END).toString()
        val fm = p.fontMetrics
        val textH = fm.descent - fm.ascent
        val ring = size * 1.1f
        val gap = size * 0.6f
        val withRing = r.height() >= (2 * ring + gap + textH) * 1.3f
        val top = r.centerY() - (if (withRing) 2 * ring + gap + textH else textH) / 2
        if (withRing) {
            val cx = r.centerX()
            val cy = top + ring
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; style = Paint.Style.STROKE; strokeWidth = max(1f, size * 0.1f); strokeCap = Paint.Cap.ROUND
            }
            c.drawCircle(cx, cy, ring - pen.strokeWidth / 2, pen)
            val arm = ring * 0.42f
            c.drawLine(cx - arm, cy, cx + arm, cy, pen)
            c.drawLine(cx, cy - arm, cx, cy + arm, pen)
            c.drawText(shown, cx, top + 2 * ring + gap - fm.ascent, p)
        } else {
            c.drawText(shown, r.centerX(), top - fm.ascent, p)
        }
    }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).roundToInt()
        return Color.rgb(ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
    }
}
