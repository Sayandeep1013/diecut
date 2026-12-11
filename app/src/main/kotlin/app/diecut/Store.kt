package app.diecut

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import java.io.File

/** Per-widget settings, keyed by widget id, and the widget being made in the app. */
object Store {
    private const val PREFS = "widgets"
    private const val SPEC = "spec_"
    private const val DRAFT = "draft"

    /** A picture copied in less than this long ago is never pruned: an editor may hold it, not yet saved. */
    private const val FRESH_MS = 10 * 60_000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun photoDir(ctx: Context): File = File(ctx.filesDir, "photos").apply { mkdirs() }

    /** The size class a widget was added as: its kind's usual size, or which of 1.1's four sizes it is. */
    fun classOf(ctx: Context, id: Int): SizeClass {
        WidgetDraw.kindOf(ctx, id)?.let { return it.size }
        val name = AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className
        return WidgetDraw.bySize.entries.firstOrNull { it.value.name == name }?.key ?: SizeClass.SMALL
    }

    /** Whether a widget has been set up yet. */
    fun has(ctx: Context, id: Int) = prefs(ctx).contains("$SPEC$id")

    fun saved(ctx: Context, id: Int): Widget? = prefs(ctx).getString("$SPEC$id", null)?.let { Widget.fromJson(it) }

    /**
     * A widget's settings. One never set up (the launcher skipped the set-up)
     * is its picker entry's first design: a clock face for 1.1's size widgets.
     */
    fun widget(ctx: Context, id: Int): Widget =
        saved(ctx, id) ?: (WidgetDraw.kindOf(ctx, id)?.let { Starter.of(it).first().template } ?: Widget(Kind.CLOCK))

    /** Save a widget, then delete the pictures nothing uses any more. */
    fun put(ctx: Context, id: Int, w: Widget) {
        save(ctx, id, w)
        pruneUnused(ctx, emptySet())
    }

    /** Save without pruning: for changes that keep the same pictures (the next photo). */
    private fun save(ctx: Context, id: Int, w: Widget) {
        prefs(ctx).edit().putString("$SPEC$id", w.toJson()).commit()
    }

    /** Forget a widget the launcher removed, and delete its pictures no other widget uses. */
    fun delete(ctx: Context, id: Int) {
        prefs(ctx).edit().remove("$SPEC$id").remove("size_$id").remove("placed_$id").commit()
        pruneUnused(ctx, emptySet())
    }

    /**
     * Delete the pictures in [photoDir] that no saved widget uses, that are
     * not in the draft and not in [keep] (an editor's pictures not saved yet).
     * Pictures copied in the last few minutes are kept too, in case an editor
     * holds them unsaved.
     */
    fun pruneUnused(ctx: Context, keep: Set<String>) {
        val p = prefs(ctx)
        val used = HashSet<String>(keep)
        for ((key, value) in p.all) {
            if (!key.startsWith(SPEC) || value !is String) continue
            // One that can't be read keeps everything: never delete on a guess.
            val w = Widget.fromJson(value) ?: return
            used += w.photos
        }
        p.getString(DRAFT, null)?.let { s -> (Widget.fromJson(s) ?: return).photos.forEach { used += it } }
        val now = System.currentTimeMillis()
        photoDir(ctx).listFiles()?.forEach { f ->
            if (f.isFile && f.name !in used && now - f.lastModified() > FRESH_MS) f.delete()
        }
    }

    /**
     * Widgets restored onto a new phone come back with new ids, and their
     * settings move with them. Pictures that did not come back are dropped.
     */
    fun restore(ctx: Context, oldIds: IntArray, newIds: IntArray) {
        val p = prefs(ctx)
        // All read first: one widget's old id can be another's new one.
        val widgets = oldIds.map { p.getString("$SPEC$it", null)?.let { s -> Widget.fromJson(s) } }
        val e = p.edit()
        // An editor does its removals before its puts, whatever the order here.
        for (id in oldIds + newIds) e.remove("$SPEC$id").remove("size_$id").remove("placed_$id")
        for ((i, id) in newIds.withIndex()) {
            val w = widgets.getOrNull(i) ?: continue
            e.putString("$SPEC$id", Photos.present(ctx, w).toJson())
        }
        e.commit()
    }

    /** Move a photo widget on to its next photo. */
    fun next(ctx: Context, id: Int) {
        val w = saved(ctx, id) ?: return
        if (w.photos.size < 2) return
        save(ctx, id, w.copy(photoIndex = (w.photoIndex + 1).mod(w.photos.size), lastTurn = System.currentTimeMillis()))
    }

    /** Move a photo widget on if its hour or day has passed (checked on each periodic update). */
    fun turnIfDue(ctx: Context, id: Int) {
        val w = saved(ctx, id) ?: return
        if (w.kind != Kind.PHOTO) return
        val now = System.currentTimeMillis()
        if (Timing.due(w.photos.size, w.change.minutes, w.lastTurn, now)) {
            save(ctx, id, w.copy(photoIndex = (w.photoIndex + 1).mod(w.photos.size), lastTurn = now))
        }
    }

    /** The widget being made in the app, not on the home screen yet: what the launcher's add callback places. */
    fun setDraft(ctx: Context, w: Widget?) {
        val e = prefs(ctx).edit()
        if (w == null) e.remove(DRAFT) else e.putString(DRAFT, w.toJson())
        e.commit()
    }

    fun draft(ctx: Context): Widget? = prefs(ctx).getString(DRAFT, null)?.let { Widget.fromJson(it) }

    /** A widget just pinned from the app, to set up when the app comes back. */
    fun setPending(ctx: Context, id: Int) = prefs(ctx).edit().putInt("pending", id).apply()

    /** The widget the launcher last added for the app (0: none since the last request). */
    fun setPinned(ctx: Context, id: Int) = prefs(ctx).edit().putInt("pinned", id).apply()

    fun pinned(ctx: Context): Int = prefs(ctx).getInt("pinned", 0)

    /** Calls [f] whenever the launcher adds a widget for the app; returns the way to stop. */
    fun watchPinned(ctx: Context, f: () -> Unit): () -> Unit {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "pinned") f() }
        prefs(ctx).registerOnSharedPreferenceChangeListener(l)
        return { prefs(ctx).unregisterOnSharedPreferenceChangeListener(l) }
    }

    /** Calls [f] whenever a widget is set pending; returns the way to stop. */
    fun watchPending(ctx: Context, f: () -> Unit): () -> Unit {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "pending") f() }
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
    /** Ink softened towards the paper: dates, second lines. */
    val soft: Int = Renderer.mix(paper, ink, 0.68f)
}

object Palettes {
    private val postRed = Color.rgb(200, 64, 47)
    private val mustard = Color.rgb(226, 177, 60)

    // Every accent is at least 3:1 on its paper, so a count in it reads.
    private val fixed = listOf(
        Palette("paper", "Paper", Color.rgb(255, 253, 248), Color.rgb(28, 27, 26), postRed),
        Palette("cream", "Cream", Color.rgb(243, 233, 210), Color.rgb(59, 47, 37), Color.rgb(176, 74, 52)),
        Palette("kraft", "Kraft", Color.rgb(201, 164, 122), Color.rgb(46, 33, 22), Color.rgb(140, 36, 28)),
        Palette("ink", "Ink", Color.rgb(27, 27, 29), Color.rgb(242, 238, 232), Color.rgb(222, 52, 40)),
        Palette("red", "Post red", postRed, Color.rgb(255, 244, 236), Color.rgb(255, 214, 110)),
        Palette("navy", "Navy", Color.rgb(35, 50, 79), Color.rgb(241, 233, 218), mustard),
        Palette("sage", "Sage", Color.rgb(169, 191, 161), Color.rgb(34, 48, 31), Color.rgb(122, 58, 44)),
        Palette("blush", "Blush", Color.rgb(239, 198, 193), Color.rgb(74, 37, 34), Color.rgb(168, 50, 62)),
        Palette("mustard", "Mustard", mustard, Color.rgb(43, 34, 16), Color.rgb(150, 40, 30)),
    )

    /** The fixed colours and two taken from the wallpaper (Material You). */
    fun all(ctx: Context): List<Palette> = fixed + listOf(
        legible(
            Palette(
                "wall_light", "Wallpaper", ctx.getColor(android.R.color.system_accent1_100),
                ctx.getColor(android.R.color.system_accent1_900), ctx.getColor(android.R.color.system_accent3_600),
            ),
        ),
        legible(
            Palette(
                "wall_deep", "Wallpaper deep", ctx.getColor(android.R.color.system_accent1_800),
                ctx.getColor(android.R.color.system_accent1_50), ctx.getColor(android.R.color.system_accent3_200),
            ),
        ),
    )

    fun resolve(ctx: Context, id: String): Palette = all(ctx).firstOrNull { it.id == id } ?: fixed[0]

    /** [p] with its accent moved towards its ink until it reads on the paper (wallpaper colours can be anything). */
    private fun legible(p: Palette): Palette {
        var accent = p.accent
        var step = 0
        while (Contrast.ratio(accent, p.paper) < 3.0 && step < 8) {
            accent = Renderer.mix(accent, p.ink, 0.25f)
            step++
        }
        return if (accent == p.accent) p else Palette(p.id, p.label, p.paper, p.ink, accent)
    }
}
