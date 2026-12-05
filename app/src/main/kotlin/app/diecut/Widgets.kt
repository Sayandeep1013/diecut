package app.diecut

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import kotlin.math.min

/** The widgets in the picker, one for each size class. Any design can go in any of them. */
abstract class DiecutWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        // Also the periodic update (every half hour), when photos take turns.
        for (id in ids) {
            Store.turnIfDue(ctx, id)
            WidgetDraw.draw(ctx, mgr, id)
        }
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) {
        Store.noteSize(ctx, id, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
        WidgetDraw.draw(ctx, mgr, id)
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        for (id in ids) Store.delete(ctx, id)
    }

    override fun onEnabled(ctx: Context) = DayAlarms.schedule(ctx)

    // Restored onto a new phone: the same widgets under new ids. onUpdate draws them next.
    override fun onRestored(ctx: Context, oldIds: IntArray, newIds: IntArray) = Store.restore(ctx, oldIds, newIds)
}

class SmallWidget : DiecutWidget()
class WideWidget : DiecutWidget()
class LargeWidget : DiecutWidget()
class TallWidget : DiecutWidget()

/** Taps that change a widget without opening anything (the next photo), and pin callbacks. */
class TapReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        when (intent.action) {
            ACTION_NEXT -> {
                Store.next(ctx, id, intent.getStringExtra(EXTRA_PIECE) ?: return)
                WidgetDraw.draw(ctx, AppWidgetManager.getInstance(ctx), id)
            }
            ACTION_PINNED -> {
                // Added from the gallery: it starts as the design picked there.
                Templates.byId(intent.getStringExtra(EXTRA_TEMPLATE))?.let { t ->
                    Store.put(ctx, id, Templates.state(ctx, t))
                    WidgetDraw.draw(ctx, AppWidgetManager.getInstance(ctx), id)
                }
                Store.setPending(ctx, id)
            }
        }
    }

    companion object {
        const val ACTION_NEXT = "app.diecut.NEXT"
        const val ACTION_PINNED = "app.diecut.PINNED"
        const val EXTRA_PIECE = "piece"
        const val EXTRA_TEMPLATE = "template"
    }
}

object WidgetDraw {
    val providers: Map<SizeClass, Class<*>> = linkedMapOf(
        SizeClass.SMALL to SmallWidget::class.java,
        SizeClass.WIDE to WideWidget::class.java,
        SizeClass.LARGE to LargeWidget::class.java,
        SizeClass.TALL to TallWidget::class.java,
    )

    private val taps = intArrayOf(
        R.id.tap0, R.id.tap1, R.id.tap2, R.id.tap3, R.id.tap4, R.id.tap5,
        R.id.tap6, R.id.tap7, R.id.tap8, R.id.tap9, R.id.tap10, R.id.tap11,
    )

    /** The small layout a live clock or date in [font] is added from: a font has to be named in a layout to reach the launcher. */
    fun clockLayout(font: Font): Int = when (font) {
        Font.SANS -> R.layout.clock_sans
        Font.LIGHT -> R.layout.clock_light
        Font.BOLD -> R.layout.clock_bold
        Font.SERIF -> R.layout.clock_serif
        Font.CONDENSED -> R.layout.clock_condensed
        Font.TYPEWRITER -> R.layout.clock_typewriter
    }

    fun allIds(ctx: Context): List<Int> {
        val mgr = AppWidgetManager.getInstance(ctx)
        return providers.values.flatMap { mgr.getAppWidgetIds(ComponentName(ctx, it)).toList() }
    }

    fun drawAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        for (id in allIds(ctx)) draw(ctx, mgr, id)
    }

    /** A widget's size in dp: portrait width x height, as the launcher reports it, or its size class's. */
    fun size(ctx: Context, id: Int): Pair<Float, Float> {
        val opts = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        val cls = Store.classOf(ctx, id)
        val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 }?.toFloat() ?: cls.w
        val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 }?.toFloat() ?: cls.h
        return w to h
    }

    /**
     * The sizes the launcher shows a widget at, in dp (upright and on its
     * side, say), near-equal ones merged; the upright size when it says none.
     */
    fun sizes(ctx: Context, id: Int): List<Pair<Float, Float>> {
        val opts = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        @Suppress("DEPRECATION")
        val given = opts.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().map { it.width to it.height }
        return Sizes.distinct(given).ifEmpty { listOf(size(ctx, id)) }
    }

    /**
     * Draw a widget: a face for each size it is shown at, so none is
     * stretched to fit another (a circle would become an oval). They share
     * the bitmap limit, so several sizes are drawn a little less sharp.
     */
    fun draw(ctx: Context, mgr: AppWidgetManager, id: Int) {
        val state = Photos.present(ctx, Store.state(ctx, id))
        val sizes = sizes(ctx, id)
        val dm = ctx.resources.displayMetrics
        val u = Sizes.scale(sizes, dm.density, Renderer.MOST_SCALE, Renderer.MAX_PIXELS, Sizes.budget(dm.widthPixels, dm.heightPixels))
        val views = if (sizes.size == 1) {
            views(ctx, id, state, sizes[0].first, sizes[0].second, u)
        } else {
            RemoteViews(sizes.associate { (w, h) -> SizeF(w, h) to views(ctx, id, state, w, h, u) })
        }
        mgr.updateAppWidget(id, views)
    }

    /**
     * One face of a widget at [w] x [h] dp, its clocks and tap targets laid
     * over it. Without an [id] (the widget picker's preview) nothing is tappable.
     */
    /** What a design looks like as a widget of [cls], before it has an id: for previews. */
    fun previewViews(ctx: Context, state: WidgetState, cls: SizeClass): RemoteViews =
        views(ctx, null, state, cls.w, cls.h, min(ctx.resources.displayMetrics.density, 2f))

    private fun views(ctx: Context, id: Int?, state: WidgetState, w: Float, h: Float, u: Float): RemoteViews {
        val views = RemoteViews(ctx.packageName, R.layout.widget)
        // A view the launcher keeps between updates is updated in place: the live clocks start again from none.
        views.removeAllViews(R.id.live)
        var act: Act = Act.Editor
        try {
            val face = Renderer.render(ctx, state, w, h, u, preview = false)
            views.setImageViewBitmap(R.id.face, face.bitmap)
            for (l in face.lives) live(ctx, views, l, face.u)
            // Confetti falls on someone's day: an animated drawable the launcher keeps playing.
            views.setViewVisibility(R.id.confetti, if (face.party && w < h * 1.8f) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.confetti_wide, if (face.party && w >= h * 1.8f) View.VISIBLE else View.GONE)
            act = face.act
            for ((i, view) in taps.withIndex()) {
                val tap = face.taps.getOrNull(i)
                if (tap == null || id == null) {
                    views.setViewVisibility(view, View.GONE)
                } else {
                    place(views, view, tap.rect)
                    views.setOnClickPendingIntent(view, pending(ctx, id, i, tap.act))
                    views.setContentDescription(view, tap.label.ifBlank { "Open" })
                }
            }
        } catch (e: Exception) {
            // A face that cannot be drawn is left blank, and a tap still opens the editor.
        }
        views.setContentDescription(R.id.face, describe(ctx, state, Classes.of(w, h)))
        if (id != null) views.setOnClickPendingIntent(R.id.face, pending(ctx, id, 16, act))
        return views
    }

    /** A live clock or date: its own small layout, in its font, moved onto the place drawn for it. */
    private fun live(ctx: Context, views: RemoteViews, l: Live, u: Float) {
        val dip = TypedValue.COMPLEX_UNIT_DIP
        if (l.analogue) {
            // The hands are bitmaps the system turns; the ticks are on the face.
            val v = RemoteViews(ctx.packageName, R.layout.clock_analog)
            val side = l.rect.width()
            place(v, R.id.clock_analog, l.rect)
            v.setIcon(R.id.clock_analog, "setDial", Icon.createWithBitmap(Renderer.dialBitmap(side)))
            v.setIcon(R.id.clock_analog, "setHourHand", Icon.createWithBitmap(Renderer.handBitmap(side, u, Renderer.Hand.HOUR, l.color)))
            v.setIcon(R.id.clock_analog, "setMinuteHand", Icon.createWithBitmap(Renderer.handBitmap(side, u, Renderer.Hand.MINUTE, l.color)))
            views.addView(R.id.live, v)
            return
        }
        val v = RemoteViews(ctx.packageName, clockLayout(l.font))
        place(v, R.id.clock_box, l.rect)
        if (l.showTime) {
            v.setViewVisibility(R.id.time, View.VISIBLE)
            v.setTextViewTextSize(R.id.time, dip, l.timeSize)
            v.setTextColor(R.id.time, l.color)
        }
        if (l.showDate) {
            v.setViewVisibility(R.id.date, View.VISIBLE)
            v.setTextViewTextSize(R.id.date, dip, l.dateSize)
            v.setTextColor(R.id.date, l.color)
            v.setCharSequence(R.id.date, "setFormat12Hour", l.format)
            v.setCharSequence(R.id.date, "setFormat24Hour", l.format)
        }
        views.addView(R.id.live, v)
    }

    /** What a widget shows and what tapping it does, for TalkBack. */
    fun describe(ctx: Context, state: WidgetState, cls: SizeClass): String {
        val single = state.design.single(cls)
        if (single == null) {
            val what = state.design.pieces(cls).joinToString(", ") { it.kind.label.lowercase() }
            return "${state.design.name.ifBlank { "Diecut" }}: $what. Opens the editor"
        }
        val c = state.of(single)
        return when (single.kind) {
            PieceKind.PHOTO -> when (c.photos.size) {
                0 -> "Photo widget, no photo yet. Opens the editor"
                1 -> "Photo. Opens the editor"
                else -> "Photo ${c.photoIndex.mod(c.photos.size) + 1} of ${c.photos.size}. Shows the next photo"
            }
            PieceKind.CLOCK -> "Clock. Opens your alarms"
            PieceKind.DATE -> "Today's date. Opens the editor"
            PieceKind.TEXT -> if (c.text.isBlank()) "Note, empty. Opens the editor" else "Note: ${c.text}. Opens the editor"
            PieceKind.APPS -> if (c.apps.isEmpty()) "Apps widget, no apps yet. Opens the editor" else "Apps widget. Opens the editor"
            PieceKind.DATES -> {
                val g = Upcoming.groups(DayBook.forContent(ctx, c), LocalDate.now(), 1).firstOrNull()
                when {
                    g == null -> "Dates widget, no dates yet. Opens the editor"
                    g.daysAway == 0 -> "Today is ${Upcoming.occasion(g.people)}. Opens the celebration"
                    g.daysAway == 1 -> "${Upcoming.occasion(g.people)} is tomorrow. Opens the editor"
                    else -> "${Upcoming.occasion(g.people)} in ${g.daysAway} days. Opens the editor"
                }
            }
        }
    }

    /** Move [view] over [r] (dp): Android 12 and later can, so taps land where things are drawn. */
    private fun place(views: RemoteViews, view: Int, r: RectF) {
        val dip = TypedValue.COMPLEX_UNIT_DIP
        views.setViewVisibility(view, View.VISIBLE)
        views.setViewLayoutWidth(view, r.width(), dip)
        views.setViewLayoutHeight(view, r.height(), dip)
        views.setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, r.left, dip)
        views.setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, r.top, dip)
    }

    /** What [act] does for widget [id]; [slot] keeps each tap's intent apart. */
    private fun pending(ctx: Context, id: Int, slot: Int, act: Act): PendingIntent {
        val code = id * 32 + slot
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return when (act) {
            is Act.App -> {
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName.unflattenFromString(act.component))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                PendingIntent.getActivity(ctx, code, i, flags)
            }
            is Act.Next -> PendingIntent.getBroadcast(
                ctx, code,
                Intent(ctx, TapReceiver::class.java).setAction(TapReceiver.ACTION_NEXT)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(TapReceiver.EXTRA_PIECE, act.piece),
                flags,
            )
            Act.Alarms -> PendingIntent.getActivity(ctx, code, Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
            Act.Calendar -> PendingIntent.getActivity(
                ctx, code,
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags,
            )
            Act.Celebrate -> PendingIntent.getActivity(
                ctx, code,
                Intent(ctx, CelebrateActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags,
            )
            Act.Editor -> PendingIntent.getActivity(ctx, code, editorIntent(ctx, id), flags)
        }
    }

    fun editorIntent(ctx: Context, id: Int): Intent = Intent(ctx, EditorActivity::class.java)
        .setData(Uri.parse("diecut://widget/$id"))
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * On Android 15 and later the widget picker can show a widget drawn by
     * the app itself, in the person's own wallpaper colours. The system
     * limits how often, so it is done once for each version of the app.
     */
    fun publishPreviews(ctx: Context) {
        if (Build.VERSION.SDK_INT < 35) return
        val prefs = ctx.getSharedPreferences("previews", Context.MODE_PRIVATE)
        val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode
        if (prefs.getLong("version", -1L) == version) return
        val mgr = AppWidgetManager.getInstance(ctx)
        val u = min(ctx.resources.displayMetrics.density, 2f)
        var all = true
        for ((cls, provider) in providers) {
            val state = Templates.state(ctx, Templates.showcase(cls))
            val done = try {
                mgr.setWidgetPreview(ComponentName(ctx, provider), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, views(ctx, null, state, cls.w, cls.h, u))
            } catch (e: Exception) {
                false
            }
            all = all && done
        }
        if (all) prefs.edit().putLong("version", version).apply()
    }
}
