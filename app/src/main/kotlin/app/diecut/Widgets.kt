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
import android.widget.RemoteViewsService
import java.time.LocalDate
import kotlin.math.min

/**
 * A Diecut widget. The picker lists one for each kind (photo, clock...),
 * each resizable. The four by size (small, wide...) came first: they are
 * hidden from the picker now but kept, so widgets placed with them stay.
 */
abstract class DiecutWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        // Also the periodic update (every half hour), when photos take turns.
        for (id in ids) {
            Store.turnIfDue(ctx, id)
            WidgetDraw.draw(ctx, mgr, id)
        }
    }

    // Resized, or turned on its side: drawn again at the new size.
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) = WidgetDraw.draw(ctx, mgr, id)

    override fun onDeleted(ctx: Context, ids: IntArray) {
        for (id in ids) Store.delete(ctx, id)
    }

    override fun onEnabled(ctx: Context) = DayAlarms.schedule(ctx)

    // Restored onto a new phone: the same widgets under new ids. onUpdate draws them next.
    override fun onRestored(ctx: Context, oldIds: IntArray, newIds: IntArray) = Store.restore(ctx, oldIds, newIds)
}

class PhotoWidget : DiecutWidget()
class ClockWidget : DiecutWidget()
class CountdownWidget : DiecutWidget()
class NoteWidget : DiecutWidget()
class AppsWidget : DiecutWidget()
class CollageWidget : DiecutWidget()

// Diecut 1.1's widgets, by size: hidden from the picker, kept for the ones already placed.
class SmallWidget : DiecutWidget()
class WideWidget : DiecutWidget()
class LargeWidget : DiecutWidget()
class TallWidget : DiecutWidget()

/** Taps that change a widget without opening anything (the next photo), and the launcher's "added" callback. */
class TapReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        when (intent.action) {
            ACTION_NEXT -> {
                Store.next(ctx, id)
                WidgetDraw.draw(ctx, AppWidgetManager.getInstance(ctx), id)
            }
            ACTION_PINNED -> {
                // Added from the app: it becomes the widget that was being made there.
                Store.draft(ctx)?.let { w ->
                    Store.put(ctx, id, w)
                    Store.setDraft(ctx, null)
                    WidgetDraw.draw(ctx, AppWidgetManager.getInstance(ctx), id)
                }
                Store.setPending(ctx, id)
                // The editor that asked is waiting to say "It's on your home screen".
                Store.setPinned(ctx, id)
            }
        }
    }

    companion object {
        const val ACTION_NEXT = "app.diecut.NEXT"
        const val ACTION_PINNED = "app.diecut.PINNED"
    }
}

object WidgetDraw {
    /** What EditorActivity is opened for: a new widget from this [Starter] (its name). */
    const val EXTRA_STARTER = "starter"

    /** Where EditorActivity starts: a [Start] name. */
    const val EXTRA_START = "start"

    /** The picker's widgets, one for each kind. */
    val kinds: Map<Kind, Class<*>> = linkedMapOf(
        Kind.PHOTO to PhotoWidget::class.java,
        Kind.CLOCK to ClockWidget::class.java,
        Kind.COUNTDOWN to CountdownWidget::class.java,
        Kind.NOTE to NoteWidget::class.java,
        Kind.APPS to AppsWidget::class.java,
        Kind.COLLAGE to CollageWidget::class.java,
    )

    /** Diecut 1.1's widgets, by size: no longer in the picker. */
    val bySize: Map<SizeClass, Class<*>> = linkedMapOf(
        SizeClass.SMALL to SmallWidget::class.java,
        SizeClass.WIDE to WideWidget::class.java,
        SizeClass.LARGE to LargeWidget::class.java,
        SizeClass.TALL to TallWidget::class.java,
    )

    private val allProviders: List<Class<*>> get() = kinds.values + bySize.values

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
        return allProviders.flatMap { mgr.getAppWidgetIds(ComponentName(ctx, it)).toList() }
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
        val w = Photos.present(ctx, Store.widget(ctx, id))
        // A stack to swipe, or a slideshow: cards the launcher holds and turns, each drawn on its own.
        if (cardsShown(w)) {
            mgr.updateAppWidget(id, cardViews(ctx, id, w))
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(id, if (w.change == Change.SWIPE) R.id.stack else R.id.flipper)
            return
        }
        val sizes = sizes(ctx, id)
        val dm = ctx.resources.displayMetrics
        val u = Sizes.scale(sizes, dm.density, Renderer.MOST_SCALE, Renderer.MAX_PIXELS, Sizes.budget(dm.widthPixels, dm.heightPixels))
        val views = if (sizes.size == 1) {
            views(ctx, id, w, sizes[0].first, sizes[0].second, u)
        } else {
            RemoteViews(sizes.associate { (wDp, hDp) -> SizeF(wDp, hDp) to views(ctx, id, w, wDp, hDp, u) })
        }
        mgr.updateAppWidget(id, views)
    }

    /** Whether [w] is shown as a stack or a slideshow of cards (it has photos to turn through). */
    fun cardsShown(w: Widget): Boolean = w.kind == Kind.PHOTO && w.change.cards && w.photos.size >= 2

    /** The stack's cards leave room above for the ones behind to peek out; a slideshow's fill the widget. */
    fun cardSize(ctx: Context, id: Int, w: Widget): Pair<Float, Float> {
        val (wDp, hDp) = size(ctx, id)
        return if (w.change == Change.SWIPE) (wDp - STACK_SIDE * 2) to (hDp - STACK_TOP - STACK_BOTTOM) else wDp to hDp
    }

    const val STACK_SIDE = 6f
    const val STACK_TOP = 18f
    const val STACK_BOTTOM = 2f

    /** The stack (swiped up or down) or slideshow (turned every few seconds); tapping a card opens the editor. */
    @Suppress("DEPRECATION")
    private fun cardViews(ctx: Context, id: Int, w: Widget): RemoteViews {
        val stack = w.change == Change.SWIPE
        val list = if (stack) R.id.stack else R.id.flipper
        val views = RemoteViews(ctx.packageName, if (stack) R.layout.widget_stack else R.layout.widget_flipper)
        val adapter = Intent(ctx, PhotoCards::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            // Each widget gets its own cards.
            .setData(Uri.parse("diecut://cards/$id/${w.change.name}"))
        views.setRemoteAdapter(list, adapter)
        if (!stack) views.setInt(R.id.flipper, "setFlipInterval", w.change.seconds * 1000)
        val open = PendingIntent.getActivity(
            ctx, id * 32 + 17, editorIntent(ctx, id),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setPendingIntentTemplate(list, open)
        views.setContentDescription(list, describe(ctx, w))
        return views
    }

    /** What [w] looks like as a widget of [cls], before it has an id: the launcher's add dialog and picker. */
    fun previewViews(ctx: Context, w: Widget, cls: SizeClass): RemoteViews =
        views(ctx, null, Photos.present(ctx, w), cls.w, cls.h, min(ctx.resources.displayMetrics.density, 2f))

    /**
     * One face of a widget at [wDp] x [hDp] dp, its clocks and tap targets
     * laid over it. Without an [id] (a preview) nothing is tappable.
     */
    private fun views(ctx: Context, id: Int?, w: Widget, wDp: Float, hDp: Float, u: Float): RemoteViews {
        val views = RemoteViews(ctx.packageName, R.layout.widget)
        // A view the launcher keeps between updates is updated in place: the live clocks start again from none.
        views.removeAllViews(R.id.live)
        var act: Act = Act.Editor(Start.NONE)
        try {
            // A preview (no id) is scaled by the launcher, so live clocks placed in dp would drift: draw them in.
            val face = Renderer.render(ctx, w, wDp, hDp, u, preview = id == null)
            views.setImageViewBitmap(R.id.face, face.bitmap)
            for (l in face.lives) live(ctx, views, l, face.u)
            // Confetti falls on someone's day: an animated drawable the launcher keeps playing.
            views.setViewVisibility(R.id.confetti, if (face.party && wDp < hDp * 1.8f) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.confetti_wide, if (face.party && wDp >= hDp * 1.8f) View.VISIBLE else View.GONE)
            act = face.act
            for ((i, view) in taps.withIndex()) {
                val tap = face.taps.getOrNull(i)
                if (tap == null || id == null) {
                    views.setViewVisibility(view, View.GONE)
                } else {
                    place(views, view, tap.rect)
                    views.setOnClickPendingIntent(view, pending(ctx, id, i, tap.act))
                    views.setContentDescription(view, tap.label.ifBlank { ctx.getString(R.string.widget_tap) })
                }
            }
        } catch (e: Exception) {
            // A face that cannot be drawn is left blank, and a tap still opens the editor.
        }
        views.setContentDescription(R.id.face, describe(ctx, w))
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
    fun describe(ctx: Context, w: Widget): String = when (w.kind) {
        Kind.PHOTO -> when {
            w.photos.isEmpty() -> ctx.getString(R.string.widget_talkback_photo_empty)
            w.photos.size == 1 -> ctx.getString(R.string.widget_talkback_photo_one)
            w.change == Change.TAP -> ctx.getString(R.string.widget_talkback_photo_tap, w.photos.size)
            w.change == Change.SWIPE -> ctx.getString(R.string.widget_talkback_photo_swipe, w.photos.size)
            w.change.seconds > 0 -> ctx.getString(R.string.widget_talkback_photo_slideshow, w.photos.size, w.change.label)
            else -> ctx.getString(
                R.string.widget_talkback_photo_timed, w.photos.size,
                if (w.change == Change.HOUR) ctx.getString(R.string.widget_talkback_every_hour) else ctx.getString(R.string.widget_talkback_every_day),
            )
        }
        Kind.COLLAGE -> if (w.cards.isEmpty()) ctx.getString(R.string.widget_talkback_collage_empty) else ctx.resources.getQuantityString(R.plurals.widget_talkback_collage, w.cards.size, w.cards.size)
        Kind.CLOCK -> ctx.getString(R.string.widget_talkback_clock)
        Kind.COUNTDOWN -> {
            val g = Upcoming.groups(DayBook.forWidget(ctx, w), LocalDate.now(), 1).firstOrNull()
            when {
                g == null -> ctx.getString(R.string.widget_talkback_countdown_empty)
                g.daysAway == 0 -> ctx.getString(R.string.widget_talkback_countdown_today, Upcoming.occasion(g.people))
                g.daysAway == 1 -> ctx.getString(R.string.widget_talkback_countdown_tomorrow, Upcoming.occasion(g.people))
                else -> ctx.getString(R.string.widget_talkback_countdown_days, Upcoming.occasion(g.people), g.daysAway)
            }
        }
        Kind.NOTE -> if (w.note.isBlank()) ctx.getString(R.string.widget_talkback_note_empty) else ctx.getString(R.string.widget_talkback_note, w.note.trim())
        Kind.APPS -> if (w.apps.isEmpty()) {
            ctx.getString(R.string.widget_talkback_apps_empty)
        } else {
            ctx.getString(R.string.widget_talkback_apps, w.apps.take(Widget.MAX_APPS).joinToString(", ") { Apps.label(ctx, it) })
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
            Act.Next -> PendingIntent.getBroadcast(
                ctx, code,
                Intent(ctx, TapReceiver::class.java).setAction(TapReceiver.ACTION_NEXT)
                    .setData(Uri.parse("diecut://next/$id"))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
                flags,
            )
            Act.Alarms -> PendingIntent.getActivity(ctx, code, Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
            Act.Celebrate -> PendingIntent.getActivity(
                ctx, code,
                Intent(ctx, CelebrateActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags,
            )
            is Act.Editor -> PendingIntent.getActivity(ctx, code, editorIntent(ctx, id, act.start), flags)
        }
    }

    /** Opens Make it yours on placed widget [id], at [start] (the photo picker, the app list...). */
    fun editorIntent(ctx: Context, id: Int, start: Start = Start.NONE): Intent = Intent(ctx, EditorActivity::class.java)
        .setData(Uri.parse("diecut://widget/$id/${start.name}"))
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .putExtra(EXTRA_START, start.name)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Ask the launcher to add [w] at [cls] (its starter's size). It is kept as
     * the draft until the launcher says which id it got ([TapReceiver.ACTION_PINNED]).
     * False when the launcher can't (the person adds it from the home screen).
     */
    fun pin(ctx: Context, w: Widget, cls: SizeClass = w.kind.size): Boolean {
        val mgr = AppWidgetManager.getInstance(ctx)
        // Some launchers say yes, then refuse, or throw when asked from the background.
        return try {
            if (!mgr.isRequestPinAppWidgetSupported) return false
            Store.setDraft(ctx, w)
            Store.setPinned(ctx, 0)
            // The launcher fills in the new widget's id, so the callback's intent is mutable (and explicit).
            val done = PendingIntent.getBroadcast(
                ctx, 1,
                Intent(ctx, TapReceiver::class.java).setAction(TapReceiver.ACTION_PINNED),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // The add dialog shows this widget, not the size's showcase.
            val extras = runCatching {
                Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, previewViews(ctx, w, cls)) }
            }.getOrNull()
            mgr.requestPinAppWidget(ComponentName(ctx, kinds.getValue(w.kind)), extras, done)
        } catch (e: Exception) {
            false
        }
    }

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
        for ((kind, provider) in kinds) {
            val cls = kind.size
            val done = try {
                mgr.setWidgetPreview(ComponentName(ctx, provider), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, views(ctx, null, showcase(ctx, kind), cls.w, cls.h, u))
            } catch (e: Exception) {
                false
            }
            all = all && done
        }
        if (all) prefs.edit().putLong("version", version).apply()
    }

    /** What the widget picker shows for [kind]: its first starter, with sample content. */
    fun showcase(ctx: Context, kind: Kind): Widget =
        Starter.of(kind).first().showcase(runCatching { Apps.suggested(ctx) }.getOrDefault(emptyList()))

    /** The kind a placed widget's picker entry stands for; null for 1.1's size widgets. */
    fun kindOf(ctx: Context, id: Int): Kind? {
        val name = AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className ?: return null
        return kinds.entries.firstOrNull { it.value.name == name }?.key
    }
}

/** The cards of a photo stack or slideshow, one photo each, drawn as the launcher asks for them. */
class PhotoCards : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        CardFactory(applicationContext, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID))
}

private class CardFactory(private val ctx: Context, private val id: Int) : RemoteViewsService.RemoteViewsFactory {
    private var w = Widget(Kind.PHOTO)
    private var size = 150f to 150f

    override fun onCreate() {}

    override fun onDataSetChanged() {
        w = Photos.present(ctx, Store.widget(ctx, id))
        size = WidgetDraw.cardSize(ctx, id, w)
    }

    override fun onDestroy() {}

    override fun getCount(): Int = if (w.kind == Kind.PHOTO) w.photos.size else 0

    override fun getViewAt(position: Int): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_card)
        try {
            val dm = ctx.resources.displayMetrics
            val u = Sizes.scale(listOf(size), dm.density, Renderer.MOST_SCALE, Renderer.MAX_PIXELS, Sizes.budget(dm.widthPixels, dm.heightPixels))
            val card = w.copy(change = Change.TAP, photoIndex = position)
            v.setImageViewBitmap(R.id.card, Renderer.picture(ctx, card, size.first, size.second, u))
        } catch (e: Exception) {
            // A card that can't be drawn stays empty; the others still turn.
        }
        v.setOnClickFillInIntent(R.id.card, Intent())
        v.setContentDescription(R.id.card, ctx.getString(R.string.widget_talkback_card, position + 1, getCount()))
        return v
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = false
}
