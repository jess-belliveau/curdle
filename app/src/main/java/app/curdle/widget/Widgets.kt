package app.curdle.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import app.curdle.MainActivity
import app.curdle.R
import app.curdle.data.Store
import app.curdle.ui.BrewCard
import java.time.ZoneId

/** Home-screen widgets. Both read the saved data directly and refresh whenever the app saves. */
object Widgets {
    /** Extras on the launch intent: which tab to open, and optionally which bag to show. */
    const val EXTRA_TAB = "app.curdle.tab"
    const val EXTRA_BAG = "app.curdle.bag"

    /** Redraws every placed widget. Cheap when none are placed. */
    fun refresh(context: Context) = runCatching {
        val mgr = AppWidgetManager.getInstance(context) ?: return@runCatching
        val stats = mgr.getAppWidgetIds(ComponentName(context, StatsWidget::class.java))
        if (stats.isNotEmpty()) StatsWidget.update(context, mgr, stats)
        val bags = mgr.getAppWidgetIds(ComponentName(context, BagsWidget::class.java))
        if (bags.isNotEmpty()) {
            BagsWidget.update(context, mgr, bags)
            @Suppress("DEPRECATION") mgr.notifyAppWidgetViewDataChanged(bags, R.id.bags_stack)
        }
    }

    internal fun openApp(context: Context, tab: String, requestCode: Int, mutable: Boolean = false): PendingIntent {
        val i = Intent(context, MainActivity::class.java).putExtra(EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // A collection's click template must be mutable so each card can fill in its bag id.
        val mut = if (mutable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val immutable = if (!mutable) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getActivity(context, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or mut or immutable)
    }
}

/** Last 7 days: brews, coffee used, average ratio and streak. */
class StatsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = update(context, mgr, ids)

    companion object {
        fun update(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val s = WidgetData.week(Store.read(context), System.currentTimeMillis(), ZoneId.systemDefault())
            val v = RemoteViews(context.packageName, R.layout.widget_stats)
            v.setTextViewText(R.id.stat_brews, s.brews.toString())
            v.setTextViewText(R.id.stat_coffee, if (s.coffeeG > 0) "${s.coffeeG.toInt()} g" else "—")
            v.setTextViewText(R.id.stat_ratio, s.avgRatio?.let { "1:${"%.1f".format(it)}" } ?: "—")
            v.setTextViewText(R.id.stat_streak, if (s.currentStreak > 0) "${s.currentStreak} d" else "—")
            val foot = when {
                s.brews == 0 -> "No brews in the last 7 days"
                else -> listOfNotNull(
                    if (s.avgSeconds > 0) "avg ${s.avgSeconds / 60}:${"%02d".format(s.avgSeconds % 60)}" else null,
                    s.avgRating?.let { "★ ${"%.1f".format(it)}" },
                    if (s.longestStreak > 1) "best streak ${s.longestStreak} d" else null,
                ).joinToString(" · ")
            }
            v.setTextViewText(R.id.stat_foot, foot)
            v.setViewVisibility(R.id.stat_foot, if (foot.isBlank()) View.GONE else View.VISIBLE)
            v.setOnClickPendingIntent(R.id.widget_root, Widgets.openApp(context, "Stats", 1))
            mgr.updateAppWidget(ids, v)
        }
    }
}

/** A swipeable stack of bags with beans left: name, roaster, a bag that empties, and grams left. */
class BagsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = update(context, mgr, ids)

    companion object {
        fun update(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            for (id in ids) {
                val v = RemoteViews(context.packageName, R.layout.widget_bags)
                val svc = Intent(context, BagsWidgetService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                svc.data = android.net.Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)) // one adapter per widget instance
                @Suppress("DEPRECATION") v.setRemoteAdapter(R.id.bags_stack, svc)
                v.setEmptyView(R.id.bags_stack, R.id.bags_empty)
                v.setPendingIntentTemplate(R.id.bags_stack, Widgets.openApp(context, "Beans", 2, mutable = true))
                v.setOnClickPendingIntent(R.id.bags_empty, Widgets.openApp(context, "Beans", 3))
                mgr.updateAppWidget(id, v)
            }
        }
    }
}

class BagsWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val context: Context) : RemoteViewsFactory {
        private var rows: List<BagRow> = emptyList()
        override fun onCreate() {}
        override fun onDataSetChanged() { rows = WidgetData.bags(Store.read(context), System.currentTimeMillis()) }
        override fun onDestroy() {}
        override fun getCount() = rows.size
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = rows.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()
        override fun hasStableIds() = true

        override fun getViewAt(position: Int): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_bag_item)
            val r = rows.getOrNull(position) ?: return v
            v.setTextViewText(R.id.bag_name, r.name)
            v.setTextViewText(R.id.bag_roaster, r.roaster)
            v.setViewVisibility(R.id.bag_roaster, if (r.roaster.isBlank()) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.bag_left, "${r.leftG} g left")
            val detail = listOfNotNull(
                if (r.startG > 0) "of ${r.startG} g" else null,
                r.daysLeft?.let { "≈ $it day${if (it == 1) "" else "s"}" },
            ).joinToString(" · ")
            v.setTextViewText(R.id.bag_detail, detail)
            v.setViewVisibility(R.id.bag_detail, if (detail.isBlank()) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.bag_count, if (rows.size > 1) "${position + 1} / ${rows.size}" else "")
            if (r.fullness != null) {
                v.setImageViewBitmap(R.id.bag_icon, BagIconBitmap.draw(r.fullness, (context.resources.displayMetrics.density * 56).toInt()))
                v.setViewVisibility(R.id.bag_icon, View.VISIBLE)
            } else v.setViewVisibility(R.id.bag_icon, View.GONE)
            v.setOnClickFillInIntent(R.id.bag_card, Intent().putExtra(Widgets.EXTRA_BAG, r.id))
            return v
        }
    }
}

/** The in-app bag icon (see ui/BagIcon.kt), drawn to a bitmap for widgets in the share card's Espresso colours. */
internal object BagIconBitmap {
    private const val LOW = 0.15f

    fun draw(fullness: Float, px: Int): Bitmap {
        val pal = BrewCard.Palette.ESPRESSO
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = px.toFloat(); val h = px.toFloat()
        val stroke = (w * 0.07f).coerceAtLeast(2f)
        val top = h * 0.24f; val l = w * 0.18f; val r = w * 0.82f
        val bl = w * 0.12f; val br = w * 0.88f; val bottom = h * 0.94f; val k = w * 0.1f
        val body = Path().apply {
            moveTo(l, top); lineTo(r, top); lineTo(br, bottom - k)
            quadTo(br, bottom, br - k, bottom); lineTo(bl + k, bottom)
            quadTo(bl, bottom, bl, bottom - k); close()
        }
        val f = fullness.coerceIn(0f, 1f)
        if (f > 0f) {
            c.save(); c.clipPath(body)
            val level = bottom - (bottom - top) * f
            c.drawRect(0f, level, w, bottom, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (f < LOW) pal.star else pal.accent })
            c.restore()
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; color = pal.text; strokeJoin = Paint.Join.ROUND }
        c.drawPath(body, line)
        c.drawRect(RectF(l, h * 0.06f, r, top - stroke), line)
        return bmp
    }
}
