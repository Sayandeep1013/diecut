package app.diecut

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import java.io.File

/** Per-widget settings, keyed by widget id. */
object Store {
    private const val PREFS = "widgets"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun photoDir(ctx: Context): File = File(ctx.filesDir, "photos").apply { mkdirs() }

    /** The size class a widget was added as: which of the four it is in the picker. */
    fun classOf(ctx: Context, id: Int): SizeClass {
        val name = AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className
        return WidgetDraw.providers.entries.firstOrNull { it.value.name == name }?.key ?: SizeClass.SMALL
    }

    /** Whether a widget has been set up yet (a new one hasn't chosen a design). */
    fun has(ctx: Context, id: Int) = prefs(ctx).contains("spec_$id")

    fun saved(ctx: Context, id: Int): WidgetState? = prefs(ctx).getString("spec_$id", null)?.let { WidgetState.fromJson(it) }

    /** A widget's settings; one not set up gets its size's first design, saved. */
    fun state(ctx: Context, id: Int): WidgetState {
        saved(ctx, id)?.let { return it }
        val fresh = Templates.state(ctx, Templates.default(classOf(ctx, id)))
        prefs(ctx).edit().putString("spec_$id", fresh.toJson()).apply()
        return fresh
    }

    /** Save a widget's settings; pictures it no longer uses are deleted unless [prune] is off (the editor, which can undo). */
    fun put(ctx: Context, id: Int, state: WidgetState, prune: Boolean = true) {
        val old = saved(ctx, id)
        prefs(ctx).edit().putString("spec_$id", state.toJson()).apply()
        if (prune) old?.allPhotos()?.let { drop(ctx, it, state.allPhotos()) }
    }

    /** Delete the pictures among [those] that are not in [kept]. */
    fun drop(ctx: Context, those: Set<String>, kept: Set<String>) {
        those.filter { it !in kept }.forEach { File(photoDir(ctx), it).delete() }
    }

    fun delete(ctx: Context, id: Int) {
        saved(ctx, id)?.allPhotos()?.forEach { File(photoDir(ctx), it).delete() }
        prefs(ctx).edit().remove("spec_$id").remove("size_$id").remove("placed_$id").apply()
    }

    /**
     * Widgets restored onto a new phone come back with new ids, and their
     * settings move with them. Their size and when they were placed are not
     * kept, so the new launcher's size counts as a new placing, not as the
     * person resizing (which would stop an apps widget growing). Pictures
     * that did not come back are dropped.
     */
    fun restore(ctx: Context, oldIds: IntArray, newIds: IntArray) {
        val p = prefs(ctx)
        // All read first: one widget's old id can be another's new one.
        val states = oldIds.map { p.getString("spec_$it", null)?.let { s -> WidgetState.fromJson(s) } }
        val e = p.edit()
        // An editor does its removals before its puts, whatever the order here.
        for (id in oldIds + newIds) e.remove("spec_$id").remove("size_$id").remove("placed_$id")
        for ((i, id) in newIds.withIndex()) {
            val s = states.getOrNull(i) ?: continue
            e.putString("spec_$id", Photos.present(ctx, s).toJson())
        }
        e.apply()
    }

    /** Move a photo piece on to its next photo. */
    fun next(ctx: Context, id: Int, pieceId: String) {
        val s = state(ctx, id)
        val c = s.content[pieceId] ?: return
        if (c.photos.size < 2) return
        put(ctx, id, s.copy(content = s.content + (pieceId to c.copy(photoIndex = (c.photoIndex + 1).mod(c.photos.size), lastTurn = System.currentTimeMillis()))))
    }

    /** Move every photo piece on whose interval has passed (checked on each periodic update). */
    fun turnIfDue(ctx: Context, id: Int) {
        val s = saved(ctx, id) ?: return
        val now = System.currentTimeMillis()
        var changed = false
        val content = s.content.mapValues { (_, c) ->
            if (Timing.due(c.photos.size, c.turnMinutes, c.lastTurn, now)) {
                changed = true
                c.copy(photoIndex = (c.photoIndex + 1).mod(c.photos.size), lastTurn = now)
            } else c
        }
        if (changed) put(ctx, id, s.copy(content = content))
    }

    /**
     * Note the size the launcher gives a widget. A change well after it was
     * placed is the person resizing it, which turns growing with the apps off:
     * they chose the size.
     */
    fun noteSize(ctx: Context, id: Int, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        // Some launchers (Nothing's) report other sizes while the phone is on its side; that is not a resize.
        if (ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) return
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val old = p.getString("size_$id", null)
        val placed = p.getLong("placed_$id", 0L)
        val e = p.edit().putString("size_$id", "${w}x$h")
        if (placed == 0L) e.putLong("placed_$id", now)
        e.apply()
        // Launchers settle a new widget's size in its first moments; later changes are the person's.
        if (old != null && Timing.resized(old, w, h) && placed != 0L && now - placed > 15_000) {
            val s = saved(ctx, id) ?: return
            if (s.design.layouts.values.flatten().any { it.kind == PieceKind.APPS && it.fit }) {
                put(ctx, id, s.copy(design = s.design.mapPieces { if (it.kind == PieceKind.APPS) it.copy(fit = false) else it }))
            }
        }
    }

    /** A widget just pinned from the app, to set up when the app comes back. */
    fun setPending(ctx: Context, id: Int) = prefs(ctx).edit().putInt("pending", id).apply()

    /** Calls [f] whenever a widget is set pending; returns the way to stop. */
    fun watchPending(ctx: Context, f: () -> Unit): () -> Unit {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "pending") f() }
        prefs(ctx).registerOnSharedPreferenceChangeListener(l)
        return { prefs(ctx).unregisterOnSharedPreferenceChangeListener(l) }
    }

    fun takePending(ctx: Context): Int? {
        val id = prefs(ctx).getInt("pending", 0)
        if (id == 0) return null
        prefs(ctx).edit().remove("pending").apply()
        return id
    }
}

/** A widget's colours: the material the shape is cut from, the ink on it, and one accent. */
class Palette(val id: String, val label: String, val paper: Int, val ink: Int, val accent: Int) {
    fun of(role: Role): Int = when (role) {
        Role.INK -> ink
        Role.SOFT -> (ink and 0x00FFFFFF) or (0xB0 shl 24)
        Role.ACCENT -> accent
    }
}

object Palettes {
    private val postRed = Color.rgb(200, 64, 47)
    private val mustard = Color.rgb(226, 177, 60)

    private val fixed = listOf(
        Palette("paper", "Paper", Color.rgb(255, 253, 248), Color.rgb(28, 27, 26), postRed),
        Palette("cream", "Cream", Color.rgb(243, 233, 210), Color.rgb(59, 47, 37), Color.rgb(176, 74, 52)),
        Palette("kraft", "Kraft", Color.rgb(201, 164, 122), Color.rgb(46, 33, 22), Color.rgb(140, 36, 28)),
        Palette("ink", "Ink", Color.rgb(27, 27, 29), Color.rgb(242, 238, 232), Color.rgb(222, 52, 40)),
        Palette("red", "Post red", postRed, Color.rgb(255, 244, 236), mustard),
        Palette("navy", "Navy", Color.rgb(35, 50, 79), Color.rgb(241, 233, 218), mustard),
        Palette("sage", "Sage", Color.rgb(169, 191, 161), Color.rgb(34, 48, 31), Color.rgb(122, 58, 44)),
        Palette("blush", "Blush", Color.rgb(239, 198, 193), Color.rgb(74, 37, 34), Color.rgb(168, 50, 62)),
        Palette("mustard", "Mustard", mustard, Color.rgb(43, 34, 16), postRed),
    )

    /** The fixed colours and two taken from the wallpaper (Material You). */
    fun all(ctx: Context): List<Palette> = fixed + listOf(
        Palette(
            "wall_light", "Wallpaper", ctx.getColor(android.R.color.system_accent1_100),
            ctx.getColor(android.R.color.system_accent1_900), ctx.getColor(android.R.color.system_accent3_600),
        ),
        Palette(
            "wall_deep", "Wallpaper deep", ctx.getColor(android.R.color.system_accent1_800),
            ctx.getColor(android.R.color.system_accent1_50), ctx.getColor(android.R.color.system_accent3_200),
        ),
    )

    fun resolve(ctx: Context, id: String): Palette = all(ctx).firstOrNull { it.id == id } ?: fixed[0]
}
