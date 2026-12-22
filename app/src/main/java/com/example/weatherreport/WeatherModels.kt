package com.example.weatherreport

import android.content.Context
import android.graphics.Color
import java.util.Calendar

enum class WeatherType(
    val label: String,
    val priority: Int,
    val defaultHex: String,
    val isAdvanced: Boolean = false
) {
    // 基本の天候（最初から表示する6種）
    SUNNY("晴れ", 1, "#222222"),
    CLOUDY("くもり", 2, "#808080"),
    RAIN("雨", 4, "#00A1D1"),
    HEAVY_RAIN("大雨", 6, "#1F5F8B"),
    SNOW("雪", 5, "#80D8FF"),
    THUNDER("雷", 7, "#D9B45A"),

    // 高度な設定（折りたたんでおく3種）
    FOG("霧", 3, "#B4B8B4", isAdvanced = true),
    HAIL("ひょう", 8, "#6E8599", isAdvanced = true),
    OTHER("その他", 0, "#9E9E9E", isAdvanced = true);

    companion object {
        val basicTypes: List<WeatherType>
            get() = entries.filter { !it.isAdvanced }

        val advancedTypes: List<WeatherType>
            get() = entries.filter { it.isAdvanced }
    }
}

enum class ShapeType(val label: String) {
    CIRCLE("丸"),
    ROUNDED_SQUARE("角丸四角"),
    SQUARE("四角"),
    TRIANGLE("三角"),
    DIAMOND("ひし形"),
    HEXAGON("六角形"),
    STAR("星型"),
    CAT("猫の顔"),
    X_MARK("X型（クロス）"),
    FLOWER("花"),
    HEART("ハート"),
    SPARKLE("スパークル"),
    SHEEP("ヒツジ"),
    WOLF("オオカミ"),
    CUSTOM("手描き（カスタム）")
}

enum class SplitStyle(val label: String) {
    SINGLE("1色のみ（分割なし）"),
    VERTICAL("縦半分（左→右）"),
    DIAGONAL("斜め半分（左上→右下）"),
    YIN_YANG("勾玉（S字）"),
    HORIZONTAL("横半分（上→下）"),
    WAVE("波線（左→右）")
}

enum class TargetPeriod(val label: String) {
    CURRENT("今"),
    TODAY("今日"),
    NEXT_DAY("翌日"),
    WEEK("一週間")
}

enum class Widget2Style(val label: String) {
    ICONS("図形1＋天気マーク"),
    SHAPES_ONLY("図形1が日数分並ぶ")
}

enum class BgMode(val label: String) {
    TRANSPARENT("透過"),
    TRANSLUCENT("半透明（好きな色）"),
    FOLLOW_WEATHER("今"),
    TODAY("今日"),
    CUSTOM("好きな色")
}

enum class BgShape(val label: String) {
    ROUNDED_RECT("角丸四角"),
    PILL("カプセル型"),
    CLOUD("モクモク（雲型）"),
    ZIGZAG("ギザギザ"),
    CIRCLES("丸連なり"),
    WAVE("ウェーブ")
}

enum class OrientationMode(val label: String) {
    HORIZONTAL("横並び"),
    VERTICAL("縦並び")
}

object AppSettings {
    private const val PREF = "color_weather_prefs"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun key(base: String, widgetId: Int): String =
        if (widgetId > 0) "${base}_$widgetId" else base

    fun saveColorHex(ctx: Context, type: WeatherType, hex: String) {
        prefs(ctx).edit().putString("color_${type.name}", hex).apply()
    }
    fun getColorHex(ctx: Context, type: WeatherType): String =
        prefs(ctx).getString("color_${type.name}", type.defaultHex) ?: type.defaultHex

    fun getColorInt(ctx: Context, type: WeatherType): Int =
        parseColorSafe(getColorHex(ctx, type), type.defaultHex)

    fun saveLocation(ctx: Context, lat: Double, lon: Double, name: String) {
        prefs(ctx).edit()
            .putString("lat", lat.toString())
            .putString("lon", lon.toString())
            .putString("loc_name", name)
            .apply()
    }
    fun getLat(ctx: Context): Double = prefs(ctx).getString("lat", "35.68")?.toDoubleOrNull() ?: 35.68
    fun getLon(ctx: Context): Double = prefs(ctx).getString("lon", "139.77")?.toDoubleOrNull() ?: 139.77
    fun getLocName(ctx: Context): String = prefs(ctx).getString("loc_name", "東京") ?: "東京"

    fun setShape(ctx: Context, v: ShapeType, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("shape", widgetId), v.name).apply()
    fun getShape(ctx: Context, widgetId: Int = 0): ShapeType {
        val raw = prefs(ctx).getString(key("shape", widgetId), null)
            ?: prefs(ctx).getString("shape", "CIRCLE")!!
        return runCatching { ShapeType.valueOf(raw) }.getOrDefault(ShapeType.CIRCLE)
    }

    fun saveCustomShapePoints(ctx: Context, points: List<Pair<Float, Float>>, widgetId: Int = 0) {
        val raw = points.joinToString(";") { "${it.first},${it.second}" }
        prefs(ctx).edit()
            .putString(key("custom_shape", widgetId), raw)
            .putString("custom_shape", raw)
            .apply()
    }

    fun getCustomShapePoints(ctx: Context, widgetId: Int = 0): List<Pair<Float, Float>> {
        val raw = prefs(ctx).getString(key("custom_shape", widgetId), null)
            ?: prefs(ctx).getString("custom_shape", "")
            ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { token ->
            val xy = token.split(",")
            if (xy.size != 2) return@mapNotNull null
            val x = xy[0].toFloatOrNull() ?: return@mapNotNull null
            val y = xy[1].toFloatOrNull() ?: return@mapNotNull null
            Pair(x, y)
        }
    }

    fun setSplitStyle(ctx: Context, v: SplitStyle, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("split", widgetId), v.name).apply()
    fun getSplitStyle(ctx: Context, widgetId: Int = 0): SplitStyle {
        val raw = prefs(ctx).getString(key("split", widgetId), null)
            ?: prefs(ctx).getString("split", "DIAGONAL")!!
        return runCatching { SplitStyle.valueOf(raw) }.getOrDefault(SplitStyle.DIAGONAL)
    }

    fun setPeriod(ctx: Context, v: TargetPeriod, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("period", widgetId), v.name).apply()
    fun getPeriod(ctx: Context, widgetId: Int = 0): TargetPeriod {
        val raw = prefs(ctx).getString(key("period", widgetId), null)
            ?: prefs(ctx).getString("period", "CURRENT")!!
        return runCatching { TargetPeriod.valueOf(raw) }.getOrDefault(TargetPeriod.CURRENT)
    }

    fun setW2Days(ctx: Context, days: Int, widgetId: Int = 0) =
        prefs(ctx).edit().putInt(key("w2_days", widgetId), days.coerceIn(1, 7)).apply()
    fun getW2Days(ctx: Context, widgetId: Int = 0): Int {
        val p = prefs(ctx)
        val k = key("w2_days", widgetId)
        return (if (widgetId > 0 && p.contains(k)) p.getInt(k, 5) else p.getInt("w2_days", 5)).coerceIn(1, 7)
    }

    fun setW2Style(ctx: Context, v: Widget2Style, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("w2_style", widgetId), v.name).apply()
    fun getW2Style(ctx: Context, widgetId: Int = 0): Widget2Style {
        val raw = prefs(ctx).getString(key("w2_style", widgetId), null)
            ?: prefs(ctx).getString("w2_style", "ICONS")!!
        return runCatching { Widget2Style.valueOf(raw) }.getOrDefault(Widget2Style.ICONS)
    }

    fun setW2Orientation(ctx: Context, v: OrientationMode, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("w2_ori", widgetId), v.name).apply()
    fun getW2Orientation(ctx: Context, widgetId: Int = 0): OrientationMode {
        val raw = prefs(ctx).getString(key("w2_ori", widgetId), null)
            ?: prefs(ctx).getString("w2_ori", "HORIZONTAL")!!
        return runCatching { OrientationMode.valueOf(raw) }.getOrDefault(OrientationMode.HORIZONTAL)
    }

    fun setBgMode(ctx: Context, v: BgMode, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("w2_bg_mode", widgetId), v.name).apply()
    fun getBgMode(ctx: Context, widgetId: Int = 0): BgMode {
        val raw = prefs(ctx).getString(key("w2_bg_mode", widgetId), null)
            ?: prefs(ctx).getString("w2_bg_mode", "CUSTOM")!!
        return runCatching { BgMode.valueOf(raw) }.getOrDefault(BgMode.CUSTOM)
    }

    fun setBgCustomHex(ctx: Context, hex: String, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("w2_bg_hex", widgetId), hex).apply()
    fun getBgCustomHex(ctx: Context, widgetId: Int = 0): String =
        prefs(ctx).getString(key("w2_bg_hex", widgetId), null)
            ?: prefs(ctx).getString("w2_bg_hex", "#121212") ?: "#121212"

    // 背景の不透明度（10〜100%）
    fun setBgAlphaPercent(ctx: Context, percent: Int, widgetId: Int = 0) =
        prefs(ctx).edit().putInt(key("w2_bg_alpha", widgetId), percent.coerceIn(10, 100)).apply()
    fun getBgAlphaPercent(ctx: Context, widgetId: Int = 0): Int {
        val p = prefs(ctx)
        val k = key("w2_bg_alpha", widgetId)
        return (if (widgetId > 0 && p.contains(k)) p.getInt(k, 100) else p.getInt("w2_bg_alpha", 100))
            .coerceIn(10, 100)
    }

    // 背景の形（通常時）
    fun setBgShape(ctx: Context, v: BgShape, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("w2_bg_shape", widgetId), v.name).apply()
    fun getBgShape(ctx: Context, widgetId: Int = 0): BgShape {
        val raw = prefs(ctx).getString(key("w2_bg_shape", widgetId), null)
            ?: prefs(ctx).getString("w2_bg_shape", "ROUNDED_RECT")!!
        return runCatching { BgShape.valueOf(raw) }.getOrDefault(BgShape.ROUNDED_RECT)
    }

    // 高度機能: 天候によって背景の形を変える
    fun setBgShapeByWeatherEnabled(ctx: Context, enabled: Boolean, widgetId: Int = 0) =
        prefs(ctx).edit().putBoolean(key("w2_bg_shape_by_weather", widgetId), enabled).apply()
    fun getBgShapeByWeatherEnabled(ctx: Context, widgetId: Int = 0): Boolean {
        val p = prefs(ctx)
        val k = key("w2_bg_shape_by_weather", widgetId)
        return if (widgetId > 0 && p.contains(k)) p.getBoolean(k, false)
        else p.getBoolean("w2_bg_shape_by_weather", false)
    }

    fun defaultBgShapeForWeather(type: WeatherType): BgShape = when (type) {
        WeatherType.SUNNY -> BgShape.CIRCLES
        WeatherType.CLOUDY -> BgShape.CLOUD
        WeatherType.FOG -> BgShape.CLOUD
        WeatherType.RAIN -> BgShape.WAVE
        WeatherType.HEAVY_RAIN -> BgShape.WAVE
        WeatherType.SNOW -> BgShape.CLOUD
        WeatherType.THUNDER -> BgShape.ZIGZAG
        WeatherType.HAIL -> BgShape.ZIGZAG
        WeatherType.OTHER -> BgShape.ROUNDED_RECT
    }

    fun setBgShapeForWeather(ctx: Context, type: WeatherType, shape: BgShape, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("w2_bg_shape_${type.name}", widgetId), shape.name).apply()

    fun getBgShapeForWeather(ctx: Context, type: WeatherType, widgetId: Int = 0): BgShape {
        val raw = prefs(ctx).getString(key("w2_bg_shape_${type.name}", widgetId), null)
            ?: prefs(ctx).getString("w2_bg_shape_${type.name}", null)
            ?: return defaultBgShapeForWeather(type)
        return runCatching { BgShape.valueOf(raw) }.getOrDefault(defaultBgShapeForWeather(type))
    }

    fun getBgShapesWeatherMap(ctx: Context, widgetId: Int = 0): Map<WeatherType, BgShape> =
        WeatherType.entries.associateWith { getBgShapeForWeather(ctx, it, widgetId) }

    // 曜日ドット表示のオン・オフ
    fun setW2DotEnabled(ctx: Context, enabled: Boolean, widgetId: Int = 0) =
        prefs(ctx).edit().putBoolean(key("w2_dot_enabled", widgetId), enabled).apply()
    fun getW2DotEnabled(ctx: Context, widgetId: Int = 0): Boolean {
        val p = prefs(ctx)
        val k = key("w2_dot_enabled", widgetId)
        return if (widgetId > 0 && p.contains(k)) p.getBoolean(k, true) else p.getBoolean("w2_dot_enabled", true)
    }

    // ドットを表示する曜日（Calendar.SUNDAY〜SATURDAY、初期値は土・日）
    fun setW2DotDays(ctx: Context, days: Set<Int>, widgetId: Int = 0) {
        val raw = days.sorted().joinToString(",")
        prefs(ctx).edit().putString(key("w2_dot_days", widgetId), raw).apply()
    }
    fun getW2DotDays(ctx: Context, widgetId: Int = 0): Set<Int> {
        val p = prefs(ctx)
        val k = key("w2_dot_days", widgetId)
        val raw = when {
            widgetId > 0 && p.contains(k) -> p.getString(k, "")
            p.contains("w2_dot_days") -> p.getString("w2_dot_days", "")
            else -> return setOf(Calendar.SATURDAY, Calendar.SUNDAY)
        } ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split(",").mapNotNull { it.toIntOrNull() }.toSet()
    }

    // 曜日ごとのドット色（初期値: 平日黒 / 土青 / 日赤）
    fun defaultDotColorHex(calDay: Int): String = when (calDay) {
        Calendar.SATURDAY -> "#0A84FF"
        Calendar.SUNDAY -> "#FF3B30"
        else -> "#000000"
    }

    fun setW2DotColorHex(ctx: Context, calDay: Int, hex: String, widgetId: Int = 0) =
        prefs(ctx).edit().putString(key("w2_dot_color_$calDay", widgetId), hex).apply()

    fun getW2DotColorHex(ctx: Context, calDay: Int, widgetId: Int = 0): String =
        prefs(ctx).getString(key("w2_dot_color_$calDay", widgetId), null)
            ?: prefs(ctx).getString("w2_dot_color_$calDay", null)
            ?: defaultDotColorHex(calDay)

    fun getW2DotColorsMap(ctx: Context, widgetId: Int = 0): Map<Int, Int> {
        val days = listOf(
            Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY,
            Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY
        )
        return days.associateWith { d ->
            parseColorSafe(getW2DotColorHex(ctx, d, widgetId), defaultDotColorHex(d))
        }
    }

    fun clearWidgetSettings(ctx: Context, widgetId: Int) {
        if (widgetId <= 0) return
        val ed = prefs(ctx).edit()
            .remove(key("shape", widgetId))
            .remove(key("custom_shape", widgetId))
            .remove(key("split", widgetId))
            .remove(key("period", widgetId))
            .remove(key("w2_days", widgetId))
            .remove(key("w2_style", widgetId))
            .remove(key("w2_ori", widgetId))
            .remove(key("w2_bg_mode", widgetId))
            .remove(key("w2_bg_hex", widgetId))
            .remove(key("w2_bg_alpha", widgetId))
            .remove(key("w2_bg_shape", widgetId))
            .remove(key("w2_bg_shape_by_weather", widgetId))
            .remove(key("w2_dot_enabled", widgetId))
            .remove(key("w2_dot_days", widgetId))
        WeatherType.entries.forEach { ed.remove(key("w2_bg_shape_${it.name}", widgetId)) }
        for (d in Calendar.SUNDAY..Calendar.SATURDAY) {
            ed.remove(key("w2_dot_color_$d", widgetId))
        }
        ed.apply()
    }

    fun saveCachedWeather(
        ctx: Context,
        current: WeatherType,
        daily: List<WeatherType>,
        dailyAm: List<WeatherType>,
        dailyPm: List<WeatherType>
    ) {
        prefs(ctx).edit()
            .putString("cache_current", current.name)
            .putString("cache_daily", daily.joinToString(",") { it.name })
            .putString("cache_daily_am", dailyAm.joinToString(",") { it.name })
            .putString("cache_daily_pm", dailyPm.joinToString(",") { it.name })
            .apply()
    }

    fun getCachedCurrent(ctx: Context): WeatherType =
        runCatching { WeatherType.valueOf(prefs(ctx).getString("cache_current", "SUNNY")!!) }
            .getOrDefault(WeatherType.SUNNY)

    private fun readWeatherList(ctx: Context, keyName: String): List<WeatherType> {
        val raw = prefs(ctx).getString(keyName, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { runCatching { WeatherType.valueOf(it) }.getOrNull() }
    }

    fun getCachedDaily(ctx: Context): List<WeatherType> =
        readWeatherList(ctx, "cache_daily").ifEmpty { List(7) { WeatherType.SUNNY } }

    fun getCachedDailyPairs(ctx: Context): List<Pair<WeatherType, WeatherType>> {
        val daily = getCachedDaily(ctx)
        val am = readWeatherList(ctx, "cache_daily_am")
        val pm = readWeatherList(ctx, "cache_daily_pm")
        return daily.mapIndexed { i, d ->
            Pair(am.getOrElse(i) { d }, pm.getOrElse(i) { d })
        }
    }

    fun parseColorSafe(hex: String, fallbackHex: String): Int =
        runCatching { Color.parseColor(hex.trim()) }
            .getOrElse { Color.parseColor(fallbackHex) }
}

object WeatherEvaluator {
    fun fromWmoCode(code: Int, windSpeedKmh: Double = 0.0): WeatherType = when (code) {
        0, 1 -> WeatherType.SUNNY
        2, 3 -> WeatherType.CLOUDY
        45, 48 -> WeatherType.FOG
        51, 53, 55, 56, 57,
        61, 63, 66, 67,
        80, 81 -> WeatherType.RAIN
        65, 82 -> WeatherType.HEAVY_RAIN
        71, 73, 75, 77, 85, 86 -> WeatherType.SNOW
        95 -> WeatherType.THUNDER
        96, 99 -> WeatherType.HAIL
        else -> WeatherType.OTHER
    }

    fun pickDominant(types: List<WeatherType>): WeatherType =
        types.maxByOrNull { it.priority } ?: WeatherType.SUNNY
}