package app.diecut

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.LruCache
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * One photo on a collage: a little stamp, polaroid or framed print, laid on
 * the widget at a slant. [x] and [y] are its centre as fractions of the
 * widget's width and height, [size] its height as a fraction of the widget's
 * height, [angle] its tilt in degrees. Later cards lie on top of earlier ones.
 */
data class Card(
    val photo: String,
    val shape: Shape = Shape.STAMP,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val size: Float = 0.7f,
    val angle: Float = 0f,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("photo", photo); put("shape", shape.name)
        put("x", x.toDouble()); put("y", y.toDouble()); put("size", size.toDouble()); put("angle", angle.toDouble())
    }

    companion object {
        fun fromJson(o: JSONObject): Card = Card(
            photo = o.optString("photo"),
            shape = runCatching { Shape.valueOf(o.optString("shape")) }.getOrDefault(Shape.STAMP).let { if (it in Collage.SHAPES) it else Shape.STAMP },
            x = o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
            y = o.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f),
            size = o.optDouble("size", 0.7).toFloat().coerceIn(Collage.SMALLEST, Collage.BIGGEST),
            angle = o.optDouble("angle", 0.0).toFloat(),
        )
    }
}

/**
 * The geometry of a collage: where each card sits, what a touch lands on,
 * and a tidy scatter. Pure arithmetic, kept free of Android so it is tested.
 */
object CollageLayout {
    /** A card's width over its height: stamps and frames lie wide, polaroids stand. */
    fun aspect(shape: Shape): Float = when (shape) {
        Shape.POLAROID -> 0.84f
        Shape.FRAME -> 1.2f
        else -> 1.3f
    }

    /** A card's width and height in dp on a [wDp] x [hDp] widget. */
    fun dims(card: Card, wDp: Float, hDp: Float): Pair<Float, Float> {
        val h = card.size * hDp
        return h * aspect(card.shape) to h
    }

    /** The top card under the point ([px], [py]) in dp, or -1: each card turned back by its tilt and checked as a box. */
    fun hit(cards: List<Card>, px: Float, py: Float, wDp: Float, hDp: Float): Int {
        for (i in cards.indices.reversed()) {
            val c = cards[i]
            val (cw, ch) = dims(c, wDp, hDp)
            val dx = px - c.x * wDp
            val dy = py - c.y * hDp
            val a = Math.toRadians(-c.angle.toDouble())
            val lx = dx * cos(a) - dy * sin(a)
            val ly = dx * sin(a) + dy * cos(a)
            if (abs(lx) <= cw / 2 && abs(ly) <= ch / 2) return i
        }
        return -1
    }

    /** How big cards are when there are [n] of them: fewer, bigger. */
    /**
     * [card] moved just enough that all of it, tilt included, lies on the [wDp] x [hDp] widget,
     * so nothing is cut off at the edge. A card bigger than the widget is centred.
     */
    fun keepIn(card: Card, wDp: Float, hDp: Float): Card {
        val (cw, ch) = dims(card, wDp, hDp)
        val a = Math.toRadians(card.angle.toDouble())
        val halfW = (cw * abs(cos(a)) + ch * abs(sin(a))).toFloat() / 2 / wDp
        val halfH = (cw * abs(sin(a)) + ch * abs(cos(a))).toFloat() / 2 / hDp
        val x = if (halfW >= 0.5f) 0.5f else card.x.coerceIn(halfW, 1 - halfW)
        val y = if (halfH >= 0.5f) 0.5f else card.y.coerceIn(halfH, 1 - halfH)
        return card.copy(x = x, y = y)
    }

    fun keepIn(cards: List<Card>, wDp: Float, hDp: Float): List<Card> = cards.map { keepIn(it, wDp, hDp) }

    fun sizeFor(n: Int): Float = when {
        n <= 1 -> 0.8f
        n == 2 -> 0.72f
        n == 3 -> 0.64f
        n == 4 -> 0.58f
        else -> 0.52f
    }

    /**
     * The cards spread across the widget left to right, each a little up or
     * down and tilted a little either way, every one partly in view.
     */
    fun scatter(cards: List<Card>, wDp: Float, hDp: Float, seed: Int): List<Card> {
        if (cards.isEmpty()) return cards
        val r = Random(seed)
        val n = cards.size
        val size = sizeFor(n)
        return cards.mapIndexed { i, c ->
            val (cw, _) = dims(c.copy(size = size), wDp, hDp)
            // Centres spaced along the width; keepIn then pulls each end card fully onto the widget.
            val margin = min(0.5f, cw / 2 / wDp)
            val x = if (n == 1) 0.5f else margin + (1 - 2 * margin) * i / (n - 1)
            keepIn(
                c.copy(
                    x = x + (r.nextFloat() - 0.5f) * 0.06f,
                    y = 0.5f + (r.nextFloat() - 0.5f) * 0.18f,
                    size = size * (0.94f + r.nextFloat() * 0.12f),
                    angle = (r.nextFloat() - 0.5f) * 22f,
                ),
                wDp, hDp,
            )
        }
    }

    /** New cards for [photos], laid among [existing] ones near the middle, slanted, stamps and polaroids in turn. */
    fun place(existing: List<Card>, photos: List<String>, seed: Int): List<Card> {
        val r = Random(seed)
        val size = sizeFor(existing.size + photos.size)
        return photos.mapIndexed { i, it ->
            Card(
                photo = it, shape = if ((existing.size + i) % 2 == 0) Shape.STAMP else Shape.POLAROID,
                x = 0.2f + r.nextFloat() * 0.6f,
                y = 0.38f + r.nextFloat() * 0.24f,
                size = size,
                angle = (r.nextFloat() - 0.5f) * 20f,
            )
        }
    }
}

/** Draws a collage: each card cut and drawn like a photo widget of its own, then laid on at its slant with a soft shadow. */
object Collage {
    const val MAX_CARDS = 6
    const val SMALLEST = 0.25f
    const val BIGGEST = 1.3f

    /** The looks a card can have. */
    val SHAPES = listOf(Shape.STAMP, Shape.POLAROID, Shape.FRAME)

    /** One card as the photo widget it looks like; [i] picks a showcase's sample picture. */
    fun cardWidget(card: Card, palette: String, sample: Boolean, i: Int): Widget =
        Widget(
            Kind.PHOTO, shape = card.shape, palette = palette,
            photos = if (sample) emptyList() else listOf(card.photo), photoIndex = i, sample = sample,
        )

    private val faces = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /**
     * Card [i] of [w] drawn upright at [cwDp] x [chDp] dp, [u] px a dp. Kept,
     * so moving a card in the editor doesn't draw it again.
     */
    fun face(ctx: Context, w: Widget, i: Int, cwDp: Float, chDp: Float, u: Float): Bitmap {
        val card = w.cards[i]
        val key = "${card.photo}|${card.shape}|${w.palette}|${w.sample}|$i|${cwDp.roundToInt()}x${chDp.roundToInt()}@$u"
        faces.get(key)?.let { return it }
        return Renderer.picture(ctx, cardWidget(card, w.palette, w.sample, i), cwDp, chDp, u).also { faces.put(key, it) }
    }

    /** The soft shadow under a card face, offset down a little; [pad] px of room around it. */
    fun shadow(face: Bitmap, blur: Float): Bitmap {
        val alpha = face.extractAlpha()
        val pad = blur.roundToInt() * 2
        val out = Bitmap.createBitmap(face.width + pad * 2, face.height + pad * 2, Bitmap.Config.ALPHA_8)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(max(1f, blur), BlurMaskFilter.Blur.NORMAL) }
        Canvas(out).drawBitmap(alpha, pad.toFloat(), pad.toFloat(), p)
        return out
    }

    /** All of [w]'s cards on [c] (already scaled to dp), [wDp] x [hDp], [u] px a dp. */
    fun draw(ctx: Context, c: Canvas, w: Widget, wDp: Float, hDp: Float, u: Float) {
        val shade = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.argb(90, 0, 0, 0) }
        val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (i in w.cards.indices) {
            val card = w.cards[i]
            val (cw, ch) = CollageLayout.dims(card, wDp, hDp)
            val face = face(ctx, w, i, cw, ch, u)
            val blur = 3f * u
            val sh = shadow(face, blur)
            val pad = (sh.width - face.width) / 2f / u
            c.save()
            c.translate(card.x * wDp, card.y * hDp)
            c.rotate(card.angle)
            c.save()
            c.translate(0f, 1.5f)
            c.scale(1 / u, 1 / u)
            c.drawBitmap(sh, (-cw / 2 - pad) * u, (-ch / 2 - pad) * u, shade)
            c.restore()
            c.save()
            c.scale(1 / u, 1 / u)
            c.drawBitmap(face, -cw / 2 * u, -ch / 2 * u, smooth)
            c.restore()
            c.restore()
        }
    }
}
