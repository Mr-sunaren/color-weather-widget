package com.example.weatherreport

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews

class Widget1Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateAll(context)
        WeatherWorker.runNow(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { AppSettings.clearWidgetSettings(context, it) }
    }

    companion object {
        fun resolvePrimaryPair(ctx: Context, widgetId: Int = 0): Pair<WeatherType, WeatherType> {
            val daily = AppSettings.getCachedDaily(ctx)
            val pairs = AppSettings.getCachedDailyPairs(ctx)
            return when (AppSettings.getPeriod(ctx, widgetId)) {
                TargetPeriod.CURRENT -> {
                    val c = AppSettings.getCachedCurrent(ctx)
                    Pair(c, c)
                }
                TargetPeriod.TODAY -> {
                    pairs.first()
                }
                TargetPeriod.NEXT_DAY -> {
                    pairs.getOrElse(1) { pairs.first() }
                }
                TargetPeriod.WEEK -> {
                    val firstHalf = WeatherEvaluator.pickDominant(daily.take(3))
                    val secondHalf = WeatherEvaluator.pickDominant(daily.drop(3))
                    Pair(firstHalf, secondHalf)
                }
            }
        }

        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, Widget1Provider::class.java))
            for (id in ids) {
                val pair = resolvePrimaryPair(ctx, id)
                val bmp = ShapeRenderer.drawSingleShape(
                    shape = AppSettings.getShape(ctx, id),
                    firstColor = AppSettings.getColorInt(ctx, pair.first),
                    secondColor = AppSettings.getColorInt(ctx, pair.second),
                    splitStyle = AppSettings.getSplitStyle(ctx, id),
                    customPoints = AppSettings.getCustomShapePoints(ctx, id)
                )
                val rv = RemoteViews(ctx.packageName, R.layout.widget_1)
                rv.setImageViewBitmap(R.id.w1_shape, bmp)

                val intent = Intent(ctx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    ctx, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                rv.setOnClickPendingIntent(R.id.w1_shape, pi)
                manager.updateAppWidget(id, rv)
            }
        }
    }
}

class Widget2Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateAll(context)
        WeatherWorker.runNow(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        updateAll(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { AppSettings.clearWidgetSettings(context, it) }
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, Widget2Provider::class.java))
            val dailyPairs = AppSettings.getCachedDailyPairs(ctx)
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                val aspect = if (minW > 0 && maxH > 0) maxH.toFloat() / minW.toFloat() else 0f

                val primaryPair = Widget1Provider.resolvePrimaryPair(ctx, id)
                val bmp = ShapeRenderer.drawWidget2Custom(
                    ctx = ctx,
                    primaryPair = primaryPair,
                    dailyPairs = dailyPairs,
                    days = AppSettings.getW2Days(ctx, id),
                    shape = AppSettings.getShape(ctx, id),
                    split = AppSettings.getSplitStyle(ctx, id),
                    style = AppSettings.getW2Style(ctx, id),
                    ori = OrientationMode.HORIZONTAL, // 横並び固定
                    bgMode = AppSettings.getBgMode(ctx, id),
                    bgCustomHex = AppSettings.getBgCustomHex(ctx, id),
                    bgAlphaPercent = AppSettings.getBgAlphaPercent(ctx, id),
                    bgShape = AppSettings.getBgShape(ctx, id),
                    bgShapeByWeatherEnabled = AppSettings.getBgShapeByWeatherEnabled(ctx, id),
                    bgShapesByWeather = AppSettings.getBgShapesWeatherMap(ctx, id),
                    customPoints = AppSettings.getCustomShapePoints(ctx, id),
                    dotEnabled = AppSettings.getW2DotEnabled(ctx, id),
                    dotDays = AppSettings.getW2DotDays(ctx, id),
                    dotDayColors = AppSettings.getW2DotColorsMap(ctx, id),
                    targetAspect = aspect
                )
                val rv = RemoteViews(ctx.packageName, R.layout.widget_2)
                rv.setImageViewBitmap(R.id.w2_canvas, bmp)

                val intent = Intent(ctx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    ctx, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                rv.setOnClickPendingIntent(R.id.w2_canvas, pi)
                manager.updateAppWidget(id, rv)
            }
        }
    }
}

class Widget3Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateAll(context)
        WeatherWorker.runNow(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        updateAll(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { AppSettings.clearWidgetSettings(context, it) }
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, Widget3Provider::class.java))
            val dailyPairs = AppSettings.getCachedDailyPairs(ctx)
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                val aspect = if (minW > 0 && maxH > 0) maxH.toFloat() / minW.toFloat() else 0f

                val primaryPair = Widget1Provider.resolvePrimaryPair(ctx, id)
                val bmp = ShapeRenderer.drawWidget2Custom(
                    ctx = ctx,
                    primaryPair = primaryPair,
                    dailyPairs = dailyPairs,
                    days = AppSettings.getW2Days(ctx, id),
                    shape = AppSettings.getShape(ctx, id),
                    split = AppSettings.getSplitStyle(ctx, id),
                    style = AppSettings.getW2Style(ctx, id),
                    ori = OrientationMode.VERTICAL, // 縦並び固定
                    bgMode = AppSettings.getBgMode(ctx, id),
                    bgCustomHex = AppSettings.getBgCustomHex(ctx, id),
                    bgAlphaPercent = AppSettings.getBgAlphaPercent(ctx, id),
                    bgShape = AppSettings.getBgShape(ctx, id),
                    bgShapeByWeatherEnabled = AppSettings.getBgShapeByWeatherEnabled(ctx, id),
                    bgShapesByWeather = AppSettings.getBgShapesWeatherMap(ctx, id),
                    customPoints = AppSettings.getCustomShapePoints(ctx, id),
                    dotEnabled = AppSettings.getW2DotEnabled(ctx, id),
                    dotDays = AppSettings.getW2DotDays(ctx, id),
                    dotDayColors = AppSettings.getW2DotColorsMap(ctx, id),
                    targetAspect = aspect
                )
                val rv = RemoteViews(ctx.packageName, R.layout.widget_2)
                rv.setImageViewBitmap(R.id.w2_canvas, bmp)

                val intent = Intent(ctx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    ctx, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                rv.setOnClickPendingIntent(R.id.w2_canvas, pi)
                manager.updateAppWidget(id, rv)
            }
        }
    }
}