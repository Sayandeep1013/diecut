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
    data class App(val component: String) : Act
    data class Next(val piece: String) : Act
    data object Alarms : Act
    data object Calendar : Act
    data object Editor : Act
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
 * Draws a widget's face: the card is one bitmap, and the wallpaper shows
 * through wherever it cuts in. Each piece is drawn into a slot: the card's
 * window when it fills the card, otherwise its own box (cut to its own shape
 * if it has one). The app's previews use the same code, with the clocks drawn
 * into the picture instead of laid over it.
 */
object Renderer {

    /** Most pixels a face may have: RemoteViews bitmaps go over IPC, and big ones fail silently. */
    const val MAX_PIXELS = 1_200_000f

    /** Most pixels per dp a face is drawn at: sharper is not worth the bytes. */
    const val MOST_SCALE = 2.5f

    private class Drawn(val taps: MutableList<Tap> = mutableListOf(), val lives: MutableList<Live> = mutableListOf(), var party: Boolean = false)

    fun render(ctx: Context, state: WidgetState, w: Float, h: Float, u: Float, preview: Boolean): Face {
        val bmp = Bitmap.createBitmap(max(1, (w * u).roundToInt()), max(1, (h * u).roundToInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(u, u)
        val cls = Classes.of(w, h)
        val design = state.design
        val pieces = design.pieces(cls)
        val single = design.single(cls)
        val pal = Palettes.resolve(ctx, design.card.palette)
        // The card fills the widget, or (apps that fit) only as much of it as the icons need.
        val box = box(state, single, w, h)
        c.translate(box.left, box.top)
        val cut = design.card.shape.cut(box.width(), box.height(), cells(state, single, box.width(), box.height()))
        c.drawPath(cut.outline, fill(pal.paper))
        cut.band?.let { c.drawPath(it, fill(pal.ink)) }
        if (pieces.none { it.fill }) ground(c, cut, pal)
        val out = Drawn()
        for (piece in pieces) {
            if (piece.fill) filled(ctx, c, state, piece, cut, u, pal, preview, out)
            else placed(ctx, c, state, piece, box.width(), box.height(), u, pal, preview, out)
        }
        val act = when {
            out.party -> Act.Celebrate
            single != null && single.kind == PieceKind.PHOTO && state.of(single).photos.size > 1 -> Act.Next(single.id)
            single?.kind == PieceKind.CLOCK -> Act.Alarms
            else -> Act.Editor
        }
        val dx = box.left
        val dy = box.top
        fun RectF.moved() = RectF(left + dx, top + dy, right + dx, bottom + dy)
        return Face(
            bmp, u,
            out.taps.map { Tap(it.rect.moved(), it.act, it.label) },
            out.lives.map { Live(it.rect.moved(), it.font, it.analogue, it.showTime, it.showDate, it.timeSize, it.dateSize, it.color, it.format) },
            out.party, act,
        )
    }

    /** A piece that fills the card's window: drawn as the one-piece widgets always were. */
    private fun filled(ctx: Context, c: Canvas, state: WidgetState, piece: Piece, cut: Cut, u: Float, pal: Palette, preview: Boolean, out: Drawn) {
        val content = state.of(piece)
        // A film's clock or countdown sits in its middle frame.
        val middle = cut.frames?.let { it[it.size / 2] } ?: cut.safe
        when (piece.kind) {
            PieceKind.PHOTO -> photo(ctx, c, content, cut, u, pal)
            PieceKind.CLOCK -> {
                ground(c, cut, pal)
                out.lives += clock(ctx, c, piece, middle, pal, preview)
            }
            PieceKind.DATE -> {
                ground(c, cut, pal)
                out.lives += date(ctx, c, piece, middle, pal, preview)
            }
            PieceKind.DATES -> {
                ground(c, cut, pal)
                if (dates(ctx, c, content, middle, pal)) out.party = true
            }
            PieceKind.APPS -> {
                // Plain paper under the icons, as in the preview (a film still has its frames).
                if (cut.frames != null) ground(c, cut, pal)
                out.taps += apps(ctx, c, piece, content, cut, u, pal)
            }
            PieceKind.TEXT -> {
                ground(c, cut, pal)
                words(ctx, c, piece, content, middle, pal)
            }
        }
    }

    /** A piece in its own box on the card, turned and cut as it says. */
    private fun placed(ctx: Context, c: Canvas, state: WidgetState, piece: Piece, bw: Float, bh: Float, u: Float, pal: Palette, preview: Boolean, out: Drawn) {
        val r = RectF(piece.x * bw, piece.y * bh, (piece.x + piece.w) * bw, (piece.y + piece.h) * bh)
        if (r.width() < 2f || r.height() < 2f) return
        val content = state.of(piece)
        val turn = if (piece.turns) piece.rotation else 0f
        c.save()
        if (turn != 0f) c.rotate(turn, r.centerX(), r.centerY())
        val slot = piece.cut?.let { shape ->
            // A piece cut to a shape of its own is a scrap of paper laid on the card.
            val own = shape.cut(r.width(), r.height(), if (shape == Shape.FILM) Shape.filmFits(max(r.width(), r.height()), min(r.width(), r.height()), 1f) else 1)
            val m = Matrix().apply { setTranslate(r.left, r.top) }
            val moved = Cut(
                Path(own.outline).apply { transform(m) },
                Path(own.window).apply { transform(m) },
                RectF(own.windowRect).apply { offset(r.left, r.top) },
                RectF(own.safe).apply { offset(r.left, r.top) },
                own.band?.let { b -> Path(b).apply { transform(m) } },
                own.frames?.map { f -> RectF(f).apply { offset(r.left, r.top) } },
            )
            c.drawPath(moved.outline, fill(mix(pal.paper, pal.ink, 0.06f)).apply { setShadowLayer(3f, 0f, 1.2f, 0x40000000) })
            moved.band?.let { b -> c.drawPath(b, fill(pal.ink)) }
            moved
        } ?: Cut(Shape.rect(r), Shape.rect(r), r, r)
        val safe = slot.frames?.let { it[it.size / 2] } ?: slot.safe
        val label: String
        val act: Act?
        when (piece.kind) {
            PieceKind.PHOTO -> {
                photo(ctx, c, content, slot, u, pal)
                label = "Photo"
                act = if (content.photos.size > 1) Act.Next(piece.id) else null
            }
            PieceKind.CLOCK -> {
                out.lives += clock(ctx, c, piece, safe, pal, preview)
                label = "Clock"; act = Act.Alarms
            }
            PieceKind.DATE -> {
                out.lives += date(ctx, c, piece, safe, pal, preview)
                label = "Today's date"; act = Act.Calendar
            }
            PieceKind.DATES -> {
                val today = dates(ctx, c, content, safe, pal)
                if (today) out.party = true
                label = "Countdown"; act = if (today) Act.Celebrate else null
            }
            PieceKind.APPS -> {
                // Each app is its own tap; the turn only changes where the icons are drawn, so taps are their boxes.
                out.taps += apps(ctx, c, piece, content, slot, u, pal).map { t -> Tap(turned(t.rect, turn, r), t.act, t.label) }
                label = ""; act = null
            }
            PieceKind.TEXT -> {
                words(ctx, c, piece, content, safe, pal)
                label = ""; act = null
            }
        }
        c.restore()
        if (act != null) out.taps += Tap(turned(r, turn, r), act, label)
    }

    /** [rect] turned [degrees] about [about]'s centre: the box around it. */
    private fun turned(rect: RectF, degrees: Float, about: RectF): RectF {
        if (degrees == 0f) return RectF(rect)
        val out = RectF(rect)
        Matrix().apply { setRotate(degrees, about.centerX(), about.centerY()) }.mapRect(out)
        return out
    }

    /** Where in a [w] x [h] dp widget the card goes. */
    fun box(state: WidgetState, single: Piece?, w: Float, h: Float): RectF {
        if (single == null || single.kind != PieceKind.APPS || !single.fit) return RectF(0f, 0f, w, h)
        val n = state.of(single).apps.size
        if (n == 0) return RectF(0f, 0f, w, h)
        val shape = state.design.card.shape
        var bw: Float
        var bh: Float
        if (shape == Shape.FILM) {
            // Exactly a frame per app, along the widget's long side.
            if (w >= h) {
                bw = min(w, Shape.filmLength(h, n, 1f)); bh = h
            } else {
                bw = w; bh = min(h, Shape.filmLength(w, n, 1f))
            }
        } else {
            // Like a dock: each app gets a square cell as big as the widget
            // allows, and the card is as long as those cells, so it grows
            // with every app added until it fills the widget.
            val m = min(w, h) * 0.08f
            val labelH = if (single.labels) labelSize(w - 2 * m, h - 2 * m) * 1.6f else 0f
            val fit = Grid.fit(n, w - 2 * m, h - 2 * m, labelH)
            val side = min(fit.cellW, fit.cellH - labelH)
            bw = min(w, fit.cols * side + 2 * m)
            bh = min(h, fit.rows * (side + labelH) + 2 * m)
            when (shape) {
                // Round shapes want to be square.
                Shape.CIRCLE, Shape.SCALLOP -> { val s = min(max(bw, bh), min(w, h)); bw = s; bh = s }
                // Room for the notches.
                Shape.TICKET -> if (bw < w) bw = min(w, bw + min(bw, bh) * 0.3f)
                Shape.ARCH -> bh = min(h, bh + bw * 0.25f)
                else -> {}
            }
        }
        return RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2)
    }

    /** How many frames a film card of [w] x [h] dp has: one per app, or as many as fill it (photos take turns along it). */
    fun cells(state: WidgetState, single: Piece?, w: Float, h: Float): Int {
        if (state.design.card.shape != Shape.FILM) return 1
        val aspect = if (single?.kind == PieceKind.PHOTO) 1.3f else 1f
        val fits = Shape.filmFits(max(w, h), min(w, h), aspect)
        if (single == null || single.kind != PieceKind.APPS) return fits
        val n = state.of(single).apps.size
        return max(1, if (single.fit) n else max(n, fits))
    }

    private fun labelSize(w: Float, h: Float) = (min(w, h) * 0.075f).coerceIn(8f, 12f)

    /** A small picture of [shape] for the editor's shape rows. */
    fun thumb(ctx: Context, shape: Shape, palette: String, w: Float, h: Float, u: Float): Bitmap {
        val bmp = Bitmap.createBitmap((w * u).roundToInt(), (h * u).roundToInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(u, u)
        val pal = Palettes.resolve(ctx, palette)
        val cut = shape.cut(w, h, if (shape == Shape.FILM) Shape.filmFits(max(w, h), min(w, h), 1f) else 1)
        c.drawPath(cut.outline, fill(pal.paper))
        cut.band?.let { c.drawPath(it, fill(pal.ink)) }
        c.drawPath(cut.window, fill(mix(pal.paper, pal.ink, 0.22f)))
        return bmp
    }

    // ------------------------------------------------------------- pieces

    private fun photo(ctx: Context, c: Canvas, given: PieceContent, cut: Cut, u: Float, pal: Palette) {
        // Pictures that are gone (not restored onto a new phone, say) are passed over.
        val content = Photos.present(ctx, given)
        if (content.photos.isEmpty()) {
            c.drawPath(cut.window, fill(mix(pal.paper, pal.ink, 0.1f)))
            centred(c, "Tap to add a photo", cut.safe, min(13f, cut.safe.width() / 11f), pal.ink, Typeface.DEFAULT)
            return
        }
        val frames = cut.frames
        if (frames == null) {
            val win = cut.windowRect
            val pic = load(File(Store.photoDir(ctx), content.currentPhoto()!!), (max(win.width(), win.height()) * u).roundToInt())
            picture(c, pic, win, cut.window, pal)
            return
        }
        // A film: the photos one after another along it, starting with the current one.
        val cache = HashMap<String, Bitmap?>()
        for ((i, f) in frames.withIndex()) {
            val name = content.photos[(content.photoIndex + i).mod(content.photos.size)]
            val pic = cache.getOrPut(name) { load(File(Store.photoDir(ctx), name), (max(f.width(), f.height()) * u).roundToInt()) }
            picture(c, pic, f, Path().apply { addRoundRect(f, 2f, 2f, Path.Direction.CW) }, pal)
        }
    }

    /** [pic] cropped to fill [win], centred, inside [clip]. */
    private fun picture(c: Canvas, pic: Bitmap?, win: RectF, clip: Path, pal: Palette) {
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

    /** Pictures already decoded, so dragging a piece in the editor doesn't decode its photo every frame. */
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
    private fun clock(ctx: Context, c: Canvas, piece: Piece, safe: RectF, pal: Palette, preview: Boolean): Live {
        val ink = pal.of(piece.color)
        return if (piece.analogue) analogue(c, piece, safe, ink, preview) else digital(ctx, c, piece, safe, ink, preview)
    }

    private fun digital(ctx: Context, c: Canvas, piece: Piece, safe: RectF, ink: Int, preview: Boolean): Live {
        val face = piece.font.typeface(ctx)
        val probe = Paint().apply { typeface = face; textSize = 100f }
        val perSize = probe.measureText("00:00") / 100f
        var size = safe.width() * 0.9f / perSize
        size = min(size, safe.height() * if (piece.showDate) 0.5f else 0.64f)
        val dateSize = if (piece.showDate) max(8f, size * 0.2f) else 0f
        if (preview) {
            val time = DateFormat.format(if (DateFormat.is24HourFormat(ctx)) "H:mm" else "h:mm", Date()).toString()
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; color = ink; textAlign = Paint.Align.CENTER }
            val dp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = dateSize; color = ink; textAlign = Paint.Align.CENTER }
            val tfm = tp.fontMetrics
            val dfm = dp.fontMetrics
            val th = tfm.descent - tfm.ascent
            val dh = if (piece.showDate) dfm.descent - dfm.ascent else 0f
            val top = safe.centerY() - (th + dh) / 2
            c.drawText(time, safe.centerX(), top - tfm.ascent, tp)
            if (piece.showDate) c.drawText(DateFormat.format("EEE d MMM", Date()).toString(), safe.centerX(), top + th - dfm.ascent, dp)
        }
        return Live(RectF(safe), piece.font, false, true, piece.showDate, size, dateSize, ink, "EEE d MMM")
    }

    private fun analogue(c: Canvas, piece: Piece, safe: RectF, ink: Int, preview: Boolean): Live {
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
        return Live(box, piece.font, true, false, false, 0f, 0f, ink, "")
    }

    /** Today's date in [safe], in the piece's pattern and font, as big as fits. */
    private fun date(ctx: Context, c: Canvas, piece: Piece, safe: RectF, pal: Palette, preview: Boolean): Live {
        val ink = pal.of(piece.color)
        val face = piece.font.typeface(ctx)
        // Sized for the widest the date gets ("Wed 30 Sep"), so it never outgrows its box.
        val sample = DateFormat.format(piece.format, Date()).toString().replace(Regex("\\d"), "0") + "0"
        val size = min(fitSize(sample, face, safe.width() * 0.92f), safe.height() * 0.72f).coerceAtLeast(6f)
        if (preview) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; color = ink; textAlign = Paint.Align.CENTER }
            val fm = tp.fontMetrics
            c.drawText(DateFormat.format(piece.format, Date()).toString(), safe.centerX(), safe.centerY() - (fm.ascent + fm.descent) / 2, tp)
        }
        return Live(RectF(safe), piece.font, false, false, true, 0f, size, ink, piece.format)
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

    private fun apps(ctx: Context, c: Canvas, piece: Piece, content: PieceContent, cut: Cut, u: Float, pal: Palette): List<Tap> {
        val safe = cut.safe
        val pm = ctx.packageManager
        val entries = content.apps.mapNotNull { flat ->
            val cn = ComponentName.unflattenFromString(flat) ?: return@mapNotNull null
            val info = try { pm.getActivityInfo(cn, 0) } catch (e: Exception) { return@mapNotNull null }
            Triple(flat, info.loadIcon(pm), info.loadLabel(pm).toString())
        }
        if (entries.isEmpty()) {
            centred(c, "Tap to choose apps", safe, min(13f, safe.width() / 10f), pal.ink, Typeface.DEFAULT)
            return emptyList()
        }
        val frames = cut.frames
        val labelSize = if (!piece.labels) 0f else if (frames != null) labelSize(frames[0].width(), frames[0].height()) * 0.85f else labelSize(safe.width(), safe.height())
        val labelH = if (piece.labels) labelSize * 1.6f else 0f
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
            if (piece.mono) mono(c, e.second, px, pal) else e.second.apply { bounds = px }.draw(c)
            c.restore()
            if (piece.labels) {
                val shown = TextUtils.ellipsize(e.third, lp, cell.width() * 0.94f, TextUtils.TruncateAt.END).toString()
                c.drawText(shown, cell.centerX(), icon.bottom + labelSize * 1.25f, lp)
            }
            taps += Tap(cell, Act.App(e.first), e.third)
        }
        return taps
    }

    /** A piece's words in [r], wrapped and as big as fits; a hint when there are none yet. */
    private fun words(ctx: Context, c: Canvas, piece: Piece, content: PieceContent, box: RectF, pal: Palette) {
        // A margin inside the box, so words never touch a window's frame or a scrap's edge.
        val m = min(box.width(), box.height()) * 0.08f
        val r = RectF(box.left + m, box.top + m, box.right - m, box.bottom - m)
        val text = content.text.trim()
        if (text.isEmpty()) {
            centred(c, "Tap to write", r, min(13f, r.width() / 8f), pal.ink, Typeface.DEFAULT)
            return
        }
        val face = piece.font.typeface(ctx)
        val align = when (piece.align) {
            Align.START -> Layout.Alignment.ALIGN_NORMAL
            Align.CENTER -> Layout.Alignment.ALIGN_CENTER
            Align.END -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val width = max(1, r.width().toInt())
        val longest = text.split(Regex("\\s+"))
        fun paint(size: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face; color = pal.of(piece.color) }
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
    private fun dates(ctx: Context, c: Canvas, content: PieceContent, safe: RectF, pal: Palette): Boolean {
        val groups = Upcoming.groups(DayBook.forContent(ctx, content), LocalDate.now(), 4)
        if (groups.isEmpty()) {
            centred(c, "Tap to add dates", safe, min(13f, safe.width() / 10f), pal.ink, Typeface.DEFAULT)
            return false
        }
        val g = groups[0]
        val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val italic = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val soft = pal.of(Role.SOFT)
        val big = when (g.daysAway) { 0 -> "Today"; 1 -> "Tomorrow"; else -> "${g.daysAway}" }
        val under = if (g.daysAway > 1) "days to go" else ""
        val note = if (g.daysAway == 0) g.people.map { it.message.trim() }.filter { it.isNotEmpty() }.joinToString("\n") else ""
        val date = g.date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
        val word = g.daysAway <= 1
        if (safe.width() >= safe.height() * 1.8f) {
            // Wide: the count on the left, what and when on the right.
            val left = RectF(safe.left, safe.top, safe.left + min(safe.height() * 1.15f, safe.width() * 0.38f), safe.bottom)
            val bigSize = min(fitSize(big, light, left.width() * 0.9f), safe.height() * if (word) 0.32f else 0.62f)
            val small = (safe.height() * 0.13f).coerceIn(8f, 13f)
            stack(c, left, listOf(Line(big, bigSize, light, pal.ink), Line(under, small, medium, soft)), Layout.Alignment.ALIGN_CENTER)
            val right = RectF(left.right + safe.height() * 0.12f, safe.top, safe.right, safe.bottom)
            val after = groups.getOrNull(1)
            val next = after?.let { "Then ${Upcoming.names(it.people.map { p -> p.name })} · ${away(it.daysAway)}" }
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
            Line(big, bigSize, light, pal.ink),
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
                val whenText = away(r.daysAway)
                val row = RectF(safe.left + small, y, safe.right - small, y + rowH)
                val whenW = TextPaint().apply { textSize = small; typeface = Typeface.DEFAULT }.measureText(whenText) + small
                stack(c, RectF(row.left, row.top, row.right - whenW, row.bottom), listOf(Line(Upcoming.names(r.people.map { it.name }), small, medium, pal.ink)), Layout.Alignment.ALIGN_NORMAL)
                stack(c, RectF(row.right - whenW, row.top, row.right, row.bottom), listOf(Line(whenText, small, Typeface.DEFAULT, soft)), Layout.Alignment.ALIGN_OPPOSITE)
                y += rowH
            }
        }
        return g.daysAway == 0
    }

    private fun away(days: Int) = if (days == 1) "tomorrow" else "$days days"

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

    private fun centred(c: Canvas, s: String, r: RectF, size: Float, color: Int, face: Typeface) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = face; textAlign = Paint.Align.CENTER; alpha = 190 }
        val shown = TextUtils.ellipsize(s, p, r.width() * 0.95f, TextUtils.TruncateAt.END).toString()
        c.drawText(shown, r.centerX(), r.centerY() + size * 0.35f, p)
    }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).roundToInt()
        return Color.rgb(ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
    }
}
