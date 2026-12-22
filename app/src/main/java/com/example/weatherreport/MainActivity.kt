package com.example.weatherreport

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private enum class ForecastTab { HOURLY_24, TWO_DAYS, WEEK }

    private data class HourlyEntry(
        val dateLabel: String,
        val timeLabel: String,
        val code: Int,
        val temp: Int,
        val rainProb: Int
    )

    private data class DailyEntry(
        val dateLabel: String,
        val dayOfWeek: String,
        val code: Int,
        val maxTemp: Int,
        val minTemp: Int,
        val rainProb: Int
    )

    private data class LocationCandidate(
        val name: String,
        val detail: String,
        val lat: Double,
        val lon: Double
    )

    // iOS Dark Mode カラーパレット
    private val iosBg = "#000000"
    private val iosCard = "#1C1C1E"
    private val iosCardPressed = "#2C2C2E"
    private val iosSeparator = "#38383A"
    private val iosBlue = "#0A84FF"
    private val iosLabel = "#FFFFFF"
    private val iosSubLabel = "#8E8E93"
    private val iosHeaderText = "#8E8E93"

    private var currentTab = ForecastTab.WEEK
    private var hourlyData: List<HourlyEntry> = emptyList()
    private var dailyData: List<DailyEntry> = emptyList()

    private lateinit var rootContainer: FrameLayout
    private lateinit var forecastView: LinearLayout
    private lateinit var settingsView: ScrollView

    private lateinit var locTitle: TextView
    private lateinit var tableContainer: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var locStatus: TextView
    private lateinit var widgetListContainer: LinearLayout
    private lateinit var candidateContainer: LinearLayout
    private val tabButtons = mutableMapOf<ForecastTab, Button>()

    private var searchSeq = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WeatherWorker.schedulePeriodic(this)

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(iosBg))
        }

        forecastView = buildForecastView()
        settingsView = buildSettingsView()
        settingsView.visibility = View.GONE

        rootContainer.addView(forecastView)
        rootContainer.addView(settingsView)
        setContentView(rootContainer)

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        fetchForecast()
        maybePromptBatteryOptimization()
    }

    // ---------------------------------------------------------
    // 初回起動時のみ、バッテリー制限解除の案内ポップアップを表示
    // ---------------------------------------------------------
    private fun maybePromptBatteryOptimization() {
        val prefs = getSharedPreferences("color_weather_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("battery_prompt_shown", false)) return

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            prefs.edit().putBoolean("battery_prompt_shown", true).apply()
            return
        }

        prefs.edit().putBoolean("battery_prompt_shown", true).apply()

        AlertDialog.Builder(this)
            .setTitle("バックグラウンド更新の設定")
            .setMessage(
                "アプリを閉じていてもウィジェットの天気が自動で更新されるよう、バッテリー制限を「制限なし」に設定することをおすすめします。"
            )
            .setPositiveButton("設定する") { _, _ ->
                runCatching {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                }.onFailure {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            .setNegativeButton("あとで", null)
            .show()
    }

    // ---------------------------------------------------------
    // 配置中ウィジェット一覧（iOSのリスト行風）
    // ---------------------------------------------------------
    private fun refreshWidgetList() {
        widgetListContainer.removeAllViews()
        val mgr = AppWidgetManager.getInstance(this)
        val w1Ids = mgr.getAppWidgetIds(ComponentName(this, Widget1Provider::class.java))
        val w2Ids = mgr.getAppWidgetIds(ComponentName(this, Widget2Provider::class.java))
        val w3Ids = mgr.getAppWidgetIds(ComponentName(this, Widget3Provider::class.java))

        if (w1Ids.isEmpty() && w2Ids.isEmpty() && w3Ids.isEmpty()) {
            widgetListContainer.addView(TextView(this).apply {
                text = "まだホーム画面にウィジェットがありません。\nホーム画面を長押しして「カラーウェザー」を追加すると、ここに表示されます。"
                textSize = 13f
                setTextColor(Color.parseColor(iosSubLabel))
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setLineSpacing(dp(2).toFloat(), 1.0f)
            })
            return
        }

        val items = mutableListOf<Triple<Int, Int, Pair<String, String>>>()
        w1Ids.forEachIndexed { idx, id ->
            val shape = AppSettings.getShape(this, id).label
            val split = AppSettings.getSplitStyle(this, id).label
            val period = AppSettings.getPeriod(this, id).label
            items.add(Triple(id, 1, "ウィジェット1 #${idx + 1}" to "$shape ・ $period ・ $split"))
        }
        w2Ids.forEachIndexed { idx, id ->
            val days = AppSettings.getW2Days(this, id)
            val split = AppSettings.getSplitStyle(this, id).label
            val bgShapeLabel = if (AppSettings.getBgShapeByWeatherEnabled(this, id)) {
                "背景:天候連動"
            } else {
                "背景:${AppSettings.getBgShape(this, id).label}"
            }
            items.add(Triple(id, 2, "ウィジェット2（横） #${idx + 1}" to "${days}日分 ・ $bgShapeLabel ・ $split"))
        }
        w3Ids.forEachIndexed { idx, id ->
            val days = AppSettings.getW2Days(this, id)
            val split = AppSettings.getSplitStyle(this, id).label
            val bgShapeLabel = if (AppSettings.getBgShapeByWeatherEnabled(this, id)) {
                "背景:天候連動"
            } else {
                "背景:${AppSettings.getBgShape(this, id).label}"
            }
            items.add(Triple(id, 3, "ウィジェット3（縦） #${idx + 1}" to "${days}日分 ・ $bgShapeLabel ・ $split"))
        }

        items.forEachIndexed { index, (id, type, texts) ->
            widgetListContainer.addView(
                iosWidgetRow(
                    title = texts.first,
                    subtitle = texts.second,
                    widgetId = id,
                    iconShape = AppSettings.getShape(this, id),
                    iconSplit = AppSettings.getSplitStyle(this, id),
                    onClick = { showWidgetConfigDialog(id, type) }
                )
            )
            if (index < items.lastIndex) {
                widgetListContainer.addView(iosDivider(startInsetDp = 56))
            }
        }
    }

    private fun iosWidgetRow(
        title: String,
        subtitle: String,
        widgetId: Int,
        iconShape: ShapeType,
        iconSplit: SplitStyle,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }

            val thumb = ImageView(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                    rightMargin = dp(12)
                }
                setImageBitmap(
                    ShapeRenderer.drawSingleShape(
                        shape = iconShape,
                        firstColor = AppSettings.getColorInt(this@MainActivity, WeatherType.SUNNY),
                        secondColor = AppSettings.getColorInt(this@MainActivity, WeatherType.RAIN),
                        splitStyle = iconSplit,
                        sizePx = 96,
                        customPoints = AppSettings.getCustomShapePoints(this@MainActivity, widgetId)
                    )
                )
            }

            val textCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 15f
                setTextColor(Color.parseColor(iosLabel))
                setTypeface(typeface, Typeface.BOLD)
            })
            textCol.addView(TextView(this@MainActivity).apply {
                text = subtitle
                textSize = 12f
                setTextColor(Color.parseColor(iosSubLabel))
                setPadding(0, dp(2), 0, 0)
            })

            val chevron = TextView(this@MainActivity).apply {
                text = "›"
                textSize = 22f
                setTextColor(Color.parseColor("#636366"))
                setPadding(dp(8), 0, dp(2), 0)
            }

            addView(thumb)
            addView(textCol)
            addView(chevron)
        }
    }

    // ---------------------------------------------------------
    // 手描きで輪郭を描くカスタムView＆ダイアログ
    // ---------------------------------------------------------
    private class ShapeDrawView(context: Context) : View(context) {
        private val rawPoints = mutableListOf<PointF>()
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A84FF")
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 10, 132, 255)
            style = Paint.Style.FILL
        }
        private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38383A")
            style = Paint.Style.STROKE
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(12f, 12f), 0f)
        }

        fun clear() {
            rawPoints.clear()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            canvas.drawLine(cx, 0f, cx, height.toFloat(), guidePaint)
            canvas.drawLine(0f, cy, width.toFloat(), cy, guidePaint)

            if (rawPoints.size >= 2) {
                val p = Path()
                p.moveTo(rawPoints[0].x, rawPoints[0].y)
                for (i in 1 until rawPoints.size) {
                    p.lineTo(rawPoints[i].x, rawPoints[i].y)
                }
                if (rawPoints.size >= 3) {
                    val closed = Path(p).apply { close() }
                    canvas.drawPath(closed, fillPaint)
                }
                canvas.drawPath(p, strokePaint)
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    rawPoints.clear()
                    rawPoints.add(PointF(event.x, event.y))
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val last = rawPoints.lastOrNull()
                    if (last == null ||
                        Math.hypot((event.x - last.x).toDouble(), (event.y - last.y).toDouble()) > 6.0
                    ) {
                        rawPoints.add(PointF(event.x, event.y))
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        fun exportNormalizedPoints(): List<Pair<Float, Float>> {
            if (rawPoints.size < 3) return emptyList()
            var minX = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (pt in rawPoints) {
                if (pt.x < minX) minX = pt.x
                if (pt.x > maxX) maxX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.y > maxY) maxY = pt.y
            }
            val centerX = (minX + maxX) / 2f
            val centerY = (minY + maxY) / 2f
            val halfSpan = max(maxX - minX, maxY - minY) / 2f
            if (halfSpan < 1f) return emptyList()

            val step = max(1, rawPoints.size / 160)
            val result = mutableListOf<Pair<Float, Float>>()
            for (i in rawPoints.indices step step) {
                val pt = rawPoints[i]
                val nx = ((pt.x - centerX) / halfSpan).coerceIn(-1f, 1f)
                val ny = ((pt.y - centerY) / halfSpan).coerceIn(-1f, 1f)
                result.add(Pair(nx, ny))
            }
            return result
        }
    }

    private fun showDrawShapeDialog(onSaved: (List<Pair<Float, Float>>) -> Unit) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1C1C1E"))
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        container.addView(TextView(this).apply {
            text = "一筆書きで好きな形の輪郭を描いてください。描き終わると自動で中央にフィットし、始点と終点が閉じます。"
            textSize = 12f
            setTextColor(Color.parseColor(iosSubLabel))
            setPadding(0, 0, 0, dp(10))
        })

        val drawView = ShapeDrawView(this).apply {
            background = roundedBg("#000000", 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(260)
            )
        }
        container.addView(drawView)

        val btnClear = Button(this).apply {
            text = "描き直す（クリア）"
            isAllCaps = false
            setTextColor(Color.parseColor("#FF453A"))
            background = roundedBg("#2C2C2E", 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply { topMargin = dp(10) }
            setOnClickListener { drawView.clear() }
        }
        container.addView(btnClear)

        AlertDialog.Builder(this)
            .setTitle("手描きで形を作る")
            .setView(container)
            .setPositiveButton("この形を使う") { _, _ ->
                val pts = drawView.exportNormalizedPoints()
                if (pts.size >= 3) {
                    onSaved(pts)
                } else {
                    Toast.makeText(this, "もう少し大きく輪郭を描いてください", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    // ---------------------------------------------------------
    // ウィジェット個別設定ダイアログ（背景の形・半透明・天候別形・曜日ドット）
    // widgetType: 1=単体, 2=横並び専用, 3=縦並び専用
    // ---------------------------------------------------------
    private fun showWidgetConfigDialog(widgetId: Int, widgetType: Int) {
        val isMultiDay = widgetType == 2 || widgetType == 3
        val fixedOrientation = if (widgetType == 3) OrientationMode.VERTICAL else OrientationMode.HORIZONTAL

        var currentCustomPoints = AppSettings.getCustomShapePoints(this, widgetId)
        var currentDotEnabled = AppSettings.getW2DotEnabled(this, widgetId)
        val currentDotDays = AppSettings.getW2DotDays(this, widgetId).toMutableSet()
        var currentBgAlpha = AppSettings.getBgAlphaPercent(this, widgetId)
        var currentBgShapeByWeather = AppSettings.getBgShapeByWeatherEnabled(this, widgetId)
        val currentBgShapesMap = AppSettings.getBgShapesWeatherMap(this, widgetId).toMutableMap()
        val currentDotColorHexes = mutableMapOf<Int, String>()
        val weekItems = listOf(
            Calendar.SUNDAY to "日",
            Calendar.MONDAY to "月",
            Calendar.TUESDAY to "火",
            Calendar.WEDNESDAY to "水",
            Calendar.THURSDAY to "木",
            Calendar.FRIDAY to "金",
            Calendar.SATURDAY to "土"
        )
        weekItems.forEach { (calDay, _) ->
            currentDotColorHexes[calDay] = AppSettings.getW2DotColorHex(this, calDay, widgetId)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1C1C1E"))
            setPadding(dp(18), dp(14), dp(18), dp(10))
        }

        val previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg("#2C2C2E", 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        previewBox.addView(TextView(this).apply {
            text = when (widgetType) {
                1 -> "ウィジェット1 プレビュー（晴れのち雨の見本）"
                2 -> "ウィジェット2（横並び）プレビュー（実際の予報データ反映）"
                else -> "ウィジェット3（縦並び）プレビュー（実際の予報データ反映）"
            }
            textSize = 12f
            setTextColor(Color.parseColor("#E5E5EA"))
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })
        val previewImg = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(
                    when (widgetType) {
                        1 -> 96
                        3 -> 180
                        else -> 116
                    }
                )
            )
        }
        previewBox.addView(previewImg)
        root.addView(previewBox)

        fun fieldLabel(title: String, hint: String) {
            root.addView(TextView(this).apply {
                text = title
                textSize = 13f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(2), dp(10), 0, dp(1))
            })
            root.addView(TextView(this).apply {
                text = hint
                textSize = 11f
                setTextColor(Color.parseColor(iosSubLabel))
                setPadding(dp(2), 0, 0, dp(4))
            })
        }

        val spShape = iosSpinner(ShapeType.entries.map { it.label }, AppSettings.getShape(this, widgetId).ordinal)
        val btnDrawCustom = Button(this).apply {
            text = "✎ 指で輪郭を描いて作成 / 変更"
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.WHITE)
            background = roundedBg(iosBlue, 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply { topMargin = dp(6) }
        }
        val spSplit = iosSpinner(SplitStyle.entries.map { it.label }, AppSettings.getSplitStyle(this, widgetId).ordinal)
        val spPeriod = iosSpinner(TargetPeriod.entries.map { it.label }, AppSettings.getPeriod(this, widgetId).ordinal)

        var spDays: Spinner? = null
        var spBg: Spinner? = null
        var bgHexInput: EditText? = null
        var alphaRow: LinearLayout? = null
        var alphaLabel: TextView? = null
        var alphaSeek: SeekBar? = null
        var spBgShape: Spinner? = null
        var bgShapeByWeatherSwitch: Switch? = null
        var bgShapeWeatherContainer: LinearLayout? = null
        var dotSwitch: Switch? = null
        var dayBtnRow: LinearLayout? = null
        var dotColorContainer: LinearLayout? = null

        if (isMultiDay) {
            spDays = iosSpinner((1..7).map { "${it}日分" }, AppSettings.getW2Days(this, widgetId) - 1)
            spBg = iosSpinner(BgMode.entries.map { it.label }, AppSettings.getBgMode(this, widgetId).ordinal)
            bgHexInput = EditText(this).apply {
                hint = "例: #121212（半透明／好きな色のときに使用）"
                setText(AppSettings.getBgCustomHex(this@MainActivity, widgetId))
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#636366"))
                textSize = 14f
                background = roundedBg("#2C2C2E", 10)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }
            alphaRow = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(8), dp(2), dp(2))
            }
            alphaLabel = TextView(this).apply {
                text = "背景の不透明度: ${currentBgAlpha}%"
                textSize = 12f
                setTextColor(Color.parseColor("#E5E5EA"))
                setPadding(0, 0, 0, dp(4))
            }
            alphaSeek = SeekBar(this).apply {
                max = 90 // 10〜100%
                progress = (currentBgAlpha - 10).coerceIn(0, 90)
            }
            alphaRow.addView(alphaLabel)
            alphaRow.addView(alphaSeek)

            spBgShape = iosSpinner(BgShape.entries.map { it.label }, AppSettings.getBgShape(this, widgetId).ordinal)
            bgShapeByWeatherSwitch = Switch(this).apply {
                text = "天候によって背景の形を自動で変える"
                isChecked = currentBgShapeByWeather
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(dp(2), dp(6), dp(2), dp(6))
            }
            bgShapeWeatherContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg("#2C2C2E", 10)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }

            dotSwitch = Switch(this).apply {
                text = "指定した曜日の下に点を表示"
                isChecked = currentDotEnabled
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(dp(2), dp(6), dp(2), dp(6))
            }
            dayBtnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }
            dotColorContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg("#2C2C2E", 10)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
        }

        fun updatePreview() {
            val shape = ShapeType.entries[spShape.selectedItemPosition]
            val split = SplitStyle.entries[spSplit.selectedItemPosition]
            val period = TargetPeriod.entries[spPeriod.selectedItemPosition]
            btnDrawCustom.visibility = if (shape == ShapeType.CUSTOM) View.VISIBLE else View.GONE

            if (!isMultiDay) {
                previewImg.setImageBitmap(
                    ShapeRenderer.drawSingleShape(
                        shape = shape,
                        firstColor = AppSettings.getColorInt(this, WeatherType.SUNNY),
                        secondColor = AppSettings.getColorInt(this, WeatherType.RAIN),
                        splitStyle = split,
                        sizePx = 220,
                        customPoints = currentCustomPoints
                    )
                )
            } else {
                val bgMode = BgMode.entries[spBg!!.selectedItemPosition]
                val needColorInput = bgMode == BgMode.CUSTOM || bgMode == BgMode.TRANSLUCENT
                bgHexInput?.visibility = if (needColorInput) View.VISIBLE else View.GONE
                alphaRow?.visibility = if (bgMode == BgMode.TRANSPARENT) View.GONE else View.VISIBLE
                spBgShape?.visibility = if (currentBgShapeByWeather) View.GONE else View.VISIBLE
                bgShapeWeatherContainer?.visibility = if (currentBgShapeByWeather) View.VISIBLE else View.GONE

                val daily = AppSettings.getCachedDaily(this)
                val dailyPairs = AppSettings.getCachedDailyPairs(this)
                val primaryPair = when (period) {
                    TargetPeriod.CURRENT -> {
                        val c = AppSettings.getCachedCurrent(this)
                        Pair(c, c)
                    }
                    TargetPeriod.TODAY -> dailyPairs.first()
                    TargetPeriod.NEXT_DAY -> dailyPairs.getOrElse(1) { dailyPairs.first() }
                    TargetPeriod.WEEK -> Pair(
                        WeatherEvaluator.pickDominant(daily.take(3)),
                        WeatherEvaluator.pickDominant(daily.drop(3))
                    )
                }
                val dotColorsMap = currentDotColorHexes.mapValues { (calDay, hex) ->
                    AppSettings.parseColorSafe(hex, AppSettings.defaultDotColorHex(calDay))
                }
                val bmp = ShapeRenderer.drawWidget2Custom(
                    ctx = this,
                    primaryPair = primaryPair,
                    dailyPairs = dailyPairs,
                    days = spDays!!.selectedItemPosition + 1,
                    shape = shape,
                    split = split,
                    style = AppSettings.getW2Style(this, widgetId),
                    ori = fixedOrientation,
                    bgMode = bgMode,
                    bgCustomHex = bgHexInput!!.text.toString(),
                    bgAlphaPercent = currentBgAlpha,
                    bgShape = BgShape.entries[spBgShape!!.selectedItemPosition],
                    bgShapeByWeatherEnabled = currentBgShapeByWeather,
                    bgShapesByWeather = currentBgShapesMap,
                    customPoints = currentCustomPoints,
                    dotEnabled = currentDotEnabled,
                    dotDays = currentDotDays,
                    dotDayColors = dotColorsMap
                )
                previewImg.setImageBitmap(bmp)
                dayBtnRow?.visibility = if (currentDotEnabled) View.VISIBLE else View.GONE
                dotColorContainer?.visibility = if (currentDotEnabled) View.VISIBLE else View.GONE
            }
        }

        val listener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = updatePreview()
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        spShape.onItemSelectedListener = listener
        spSplit.onItemSelectedListener = listener
        spPeriod.onItemSelectedListener = listener
        btnDrawCustom.setOnClickListener {
            showDrawShapeDialog { pts ->
                currentCustomPoints = pts
                updatePreview()
            }
        }

        fieldLabel("図形", "丸・猫の顔・X型・星型、または「手描き（カスタム）」から選べます。")
        root.addView(spShape)
        root.addView(btnDrawCustom)
        fieldLabel("2色の分け方", "午前と午後で天気が変わるとき（例: 晴れのち雨）の見た目です。")
        root.addView(spSplit)
        fieldLabel("対象期間", "「今」は現在天気、「今日」は今日の午前・午後、「翌日」は明日の午前・午後、「一週間」は週の前半・後半です。")
        root.addView(spPeriod)

        if (isMultiDay) {
            spDays!!.onItemSelectedListener = listener
            spBgShape!!.onItemSelectedListener = listener
            spBg!!.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val mode = BgMode.entries[position]
                    if (mode == BgMode.TRANSLUCENT && currentBgAlpha >= 90) {
                        currentBgAlpha = 50
                        alphaSeek!!.progress = currentBgAlpha - 10
                        alphaLabel!!.text = "背景の不透明度: ${currentBgAlpha}%"
                    } else if (mode == BgMode.CUSTOM && currentBgAlpha == 50) {
                        currentBgAlpha = 100
                        alphaSeek!!.progress = 90
                        alphaLabel!!.text = "背景の不透明度: 100%"
                    }
                    updatePreview()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
            bgHexInput!!.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = updatePreview()
            })
            alphaSeek!!.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    currentBgAlpha = progress + 10
                    alphaLabel!!.text = "背景の不透明度: ${currentBgAlpha}%"
                    updatePreview()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })

            fieldLabel("表示日数", "並べる日数（1〜7日）を選びます。")
            root.addView(spDays)
            fieldLabel("背景色・透明度", "透過・半透明（好きな色）・今・今日・好きな色から選べます。")
            root.addView(spBg)
            root.addView(bgHexInput)
            root.addView(alphaRow)

            fieldLabel("背景の形", "角丸四角・カプセル型・モクモク・ギザギザ・丸連なり・ウェーブから選べます。")
            root.addView(spBgShape)
            root.addView(bgShapeByWeatherSwitch)
            bgShapeByWeatherSwitch!!.setOnCheckedChangeListener { _, isChecked ->
                currentBgShapeByWeather = isChecked
                updatePreview()
            }

            WeatherType.entries.forEach { wt ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                }
                val lbl = TextView(this).apply {
                    text = wt.label
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(dp(116), LinearLayout.LayoutParams.WRAP_CONTENT)
                }
                val sp = Spinner(this).apply {
                    adapter = ArrayAdapter(
                        this@MainActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        BgShape.entries.map { it.label }
                    )
                    val cur = currentBgShapesMap[wt] ?: AppSettings.defaultBgShapeForWeather(wt)
                    setSelection(cur.ordinal)
                    background = roundedBg("#1C1C1E", 8)
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                            currentBgShapesMap[wt] = BgShape.entries[pos]
                            updatePreview()
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) {}
                    }
                }
                row.addView(lbl)
                row.addView(sp)
                bgShapeWeatherContainer!!.addView(row)
            }
            root.addView(bgShapeWeatherContainer)

            fieldLabel("曜日の目印（点）", "選んだ曜日の下に点を表示し、曜日ごとに色を指定できます。")
            root.addView(dotSwitch)
            dotSwitch!!.setOnCheckedChangeListener { _, isChecked ->
                currentDotEnabled = isChecked
                updatePreview()
            }

            weekItems.forEachIndexed { idx, (calDay, label) ->
                val chip = TextView(this).apply {
                    text = label
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTypeface(typeface, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                        if (idx < weekItems.lastIndex) rightMargin = dp(4)
                    }
                    fun refreshStyle() {
                        val on = currentDotDays.contains(calDay)
                        background = roundedBg(if (on) iosBlue else "#2C2C2E", 10)
                        setTextColor(if (on) Color.WHITE else Color.parseColor(iosSubLabel))
                    }
                    refreshStyle()
                    setOnClickListener {
                        if (currentDotDays.contains(calDay)) {
                            currentDotDays.remove(calDay)
                        } else {
                            currentDotDays.add(calDay)
                        }
                        refreshStyle()
                        updatePreview()
                    }
                }
                dayBtnRow!!.addView(chip)

                val colorRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(5), 0, dp(5))
                }
                val swatch = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                        rightMargin = dp(10)
                    }
                    background = circleBg(
                        AppSettings.parseColorSafe(
                            currentDotColorHexes[calDay] ?: AppSettings.defaultDotColorHex(calDay),
                            AppSettings.defaultDotColorHex(calDay)
                        )
                    )
                }
                val dayLabel = TextView(this).apply {
                    text = "${label}曜日の点の色"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val colorEdit = EditText(this).apply {
                    setText(currentDotColorHexes[calDay])
                    textSize = 13f
                    setTextColor(Color.parseColor("#E5E5EA"))
                    gravity = Gravity.END
                    background = roundedBg("#1C1C1E", 8)
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                    layoutParams = LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.WRAP_CONTENT)
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                        override fun afterTextChanged(s: Editable?) {
                            val txt = s?.toString()?.trim().orEmpty()
                            currentDotColorHexes[calDay] = txt
                            runCatching {
                                val parsed = Color.parseColor(txt)
                                swatch.background = circleBg(parsed)
                                updatePreview()
                            }
                        }
                    })
                }
                colorRow.addView(swatch)
                colorRow.addView(dayLabel)
                colorRow.addView(colorEdit)
                dotColorContainer!!.addView(colorRow)
            }
            root.addView(dayBtnRow)
            root.addView(dotColorContainer)
        }

        updatePreview()

        val title = when (widgetType) {
            1 -> "ウィジェット1 の設定"
            2 -> "ウィジェット2（横並び）の設定"
            else -> "ウィジェット3（縦並び）の設定"
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(ScrollView(this).apply {
                setBackgroundColor(Color.parseColor("#1C1C1E"))
                addView(root)
            })
            .setPositiveButton("保存") { _, _ ->
                if (currentCustomPoints.size >= 3) {
                    AppSettings.saveCustomShapePoints(this, currentCustomPoints, widgetId)
                }
                AppSettings.setShape(this, ShapeType.entries[spShape.selectedItemPosition], widgetId)
                AppSettings.setSplitStyle(this, SplitStyle.entries[spSplit.selectedItemPosition], widgetId)
                AppSettings.setPeriod(this, TargetPeriod.entries[spPeriod.selectedItemPosition], widgetId)
                if (isMultiDay) {
                    AppSettings.setW2Days(this, spDays!!.selectedItemPosition + 1, widgetId)
                    AppSettings.setBgMode(this, BgMode.entries[spBg!!.selectedItemPosition], widgetId)
                    AppSettings.setBgCustomHex(this, bgHexInput!!.text.toString(), widgetId)
                    AppSettings.setBgAlphaPercent(this, currentBgAlpha, widgetId)
                    AppSettings.setBgShape(this, BgShape.entries[spBgShape!!.selectedItemPosition], widgetId)
                    AppSettings.setBgShapeByWeatherEnabled(this, currentBgShapeByWeather, widgetId)
                    currentBgShapesMap.forEach { (wt, sh) ->
                        AppSettings.setBgShapeForWeather(this, wt, sh, widgetId)
                    }
                    AppSettings.setW2DotEnabled(this, currentDotEnabled, widgetId)
                    AppSettings.setW2DotDays(this, currentDotDays, widgetId)
                    currentDotColorHexes.forEach { (calDay, hex) ->
                        AppSettings.setW2DotColorHex(this, calDay, hex, widgetId)
                    }
                }
                Widget1Provider.updateAll(this)
                Widget2Provider.updateAll(this)
                Widget3Provider.updateAll(this)
                refreshWidgetList()
                Toast.makeText(this, "保存して反映しました", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    // ---------------------------------------------------------
    // 1. 天気予報メイン画面（普通の表形式）
    // ---------------------------------------------------------
    private fun buildForecastView(): LinearLayout {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(12))
        }
        locTitle = TextView(this).apply {
            text = AppSettings.getLocName(this@MainActivity)
            textSize = 24f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnRefresh = smallHeaderButton("更新") { fetchForecast() }
        val btnOpenSettings = smallHeaderButton("設定") {
            refreshWidgetList()
            forecastView.visibility = View.GONE
            settingsView.visibility = View.VISIBLE
        }
        header.addView(locTitle)
        header.addView(btnRefresh)
        header.addView(spaceW(8))
        header.addView(btnOpenSettings)
        page.addView(header)

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundedBg("#1C1C1E", 10)
            setPadding(dp(3), dp(3), dp(3), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        listOf(
            ForecastTab.HOURLY_24 to "1時間ごと",
            ForecastTab.TWO_DAYS to "2日間",
            ForecastTab.WEEK to "1週間"
        ).forEach { (tab, label) ->
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 13f
                stateListAnimator = null
                minHeight = 0
                minimumHeight = 0
                includeFontPadding = false
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setOnClickListener {
                    currentTab = tab
                    updateTabStyles()
                    renderTable()
                }
            }
            tabButtons[tab] = btn
            tabRow.addView(btn)
        }
        page.addView(tabRow)
        updateTabStyles()

        statusText = TextView(this).apply {
            text = "読み込み中..."
            textSize = 12f
            setTextColor(Color.parseColor(iosSubLabel))
            setPadding(dp(6), 0, 0, dp(8))
        }
        page.addView(statusText)

        tableContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(iosCard, 14)
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        page.addView(tableContainer)

        return page
    }

    private fun updateTabStyles() {
        tabButtons.forEach { (tab, btn) ->
            val selected = tab == currentTab
            btn.background = if (selected) roundedBg("#3A3A3C", 8) else null
            btn.setTextColor(if (selected) Color.WHITE else Color.parseColor(iosSubLabel))
        }
    }

    private fun renderTable() {
        tableContainer.removeAllViews()
        if (hourlyData.isEmpty() && dailyData.isEmpty()) return

        val outerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), 0, dp(8), 0)
        }
        val hScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val rightRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hScroll.addView(rightRow)

        val isWeek = currentTab == ForecastTab.WEEK
        val labels = if (isWeek) {
            listOf("日", "天気", "最高", "最低", "降水")
        } else {
            listOf("日時", "天気", "気温", "降水")
        }
        val rowHeights = if (isWeek) {
            listOf(44, 62, 36, 36, 36)
        } else {
            listOf(44, 62, 36, 36)
        }

        labels.forEachIndexed { i, lbl ->
            leftCol.addView(cellText(lbl, dp(48), dp(rowHeights[i]), iosSubLabel, 12f, true))
        }

        if (isWeek) {
            dailyData.forEach { d ->
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val dateColor = when (d.dayOfWeek) {
                    "土" -> "#5BA4FF"
                    "日" -> "#FF6E6E"
                    else -> "#E6EDF3"
                }
                col.addView(cellText("${d.dateLabel}\n(${d.dayOfWeek})", dp(68), dp(rowHeights[0]), dateColor, 12f, true))
                col.addView(weatherBadge(d.code, dp(68), dp(rowHeights[1])))
                col.addView(cellText("${d.maxTemp}℃", dp(68), dp(rowHeights[2]), "#FF8A65", 13f, true))
                col.addView(cellText("${d.minTemp}℃", dp(68), dp(rowHeights[3]), "#64B5F6", 13f, false))
                col.addView(cellText("${d.rainProb}%", dp(68), dp(rowHeights[4]), "#CFD8DC", 12f, false))
                rightRow.addView(col)
            }
        } else {
            val list = if (currentTab == ForecastTab.HOURLY_24) hourlyData.take(24) else hourlyData.take(48)
            list.forEach { h ->
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                col.addView(cellText("${h.dateLabel}\n${h.timeLabel}", dp(62), dp(rowHeights[0]), "#E6EDF3", 11f, true))
                col.addView(weatherBadge(h.code, dp(62), dp(rowHeights[1])))
                col.addView(cellText("${h.temp}℃", dp(62), dp(rowHeights[2]), "#FFFFFF", 13f, true))
                col.addView(cellText("${h.rainProb}%", dp(62), dp(rowHeights[3]), "#90CAF9", 12f, false))
                rightRow.addView(col)
            }
        }

        outerRow.addView(leftCol)
        outerRow.addView(hScroll)
        tableContainer.addView(outerRow)
    }

    private fun weatherBadge(code: Int, w: Int, h: Int): FrameLayout {
        val (label, bgHex, textHex) = when (code) {
            0 -> Triple("快晴", "#3D3118", "#FFD54F")
            1 -> Triple("晴れ", "#3D3118", "#FFE082")
            2, 3 -> Triple("くもり", "#2C2C2E", "#CFD8DC")
            45, 48 -> Triple("霧", "#2C2C2E", "#B4B8B4")
            51, 53, 55, 56, 57,
            61, 63, 66, 67,
            80, 81 -> Triple("雨", "#17375B", "#64B5F6")
            65, 82 -> Triple("大雨", "#102840", "#4FC3F7")
            71, 73, 75, 77, 85, 86 -> Triple("雪", "#283945", "#E1F5FE")
            95 -> Triple("雷", "#3D331B", "#D9B45A")
            96, 99 -> Triple("ひょう", "#24303B", "#9FB0BE")
            else -> Triple("その他", "#2C2C2E", "#9E9E9E")
        }
        val wrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(w, h)
        }
        val badge = TextView(this).apply {
            text = label
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(textHex))
            gravity = Gravity.CENTER
            background = roundedBg(bgHex, 8)
            layoutParams = FrameLayout.LayoutParams(w - dp(8), h - dp(16), Gravity.CENTER)
        }
        wrap.addView(badge)
        return wrap
    }

    private fun cellText(text: String, w: Int, h: Int, colorHex: String, sizeSp: Float, bold: Boolean): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(Color.parseColor(colorHex))
            gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(w, h)
        }

    // ---------------------------------------------------------
    // 2. Open-Meteoから予報取得（現地時間自動対応）
    // ---------------------------------------------------------
    private fun fetchForecast() {
        statusText.text = "最新の天気を取得中..."
        val lat = AppSettings.getLat(this)
        val lon = AppSettings.getLon(this)
        locTitle.text = AppSettings.getLocName(this)

        thread {
            try {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast" +
                            "?latitude=$lat&longitude=$lon" +
                            "&hourly=temperature_2m,precipitation_probability,weather_code" +
                            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                            "&forecast_days=7&timezone=auto"
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                conn.disconnect()

                val hObj = json.getJSONObject("hourly")
                val hTimes = hObj.getJSONArray("time")
                val hTemps = hObj.getJSONArray("temperature_2m")
                val hProbs = hObj.getJSONArray("precipitation_probability")
                val hCodes = hObj.getJSONArray("weather_code")

                val nowParser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.JAPAN)
                val nowMs = System.currentTimeMillis() - 3600_000L
                val parsedHourly = mutableListOf<HourlyEntry>()
                for (i in 0 until hTimes.length()) {
                    val raw = hTimes.getString(i)
                    val ms = nowParser.parse(raw)?.time ?: continue
                    if (ms < nowMs) continue
                    val md = raw.substring(5, 10).replace("-", "/")
                    val hm = raw.substring(11, 16)
                    parsedHourly.add(
                        HourlyEntry(
                            dateLabel = md,
                            timeLabel = hm,
                            code = hCodes.optInt(i, 0),
                            temp = hTemps.optDouble(i, 0.0).roundToInt(),
                            rainProb = hProbs.optInt(i, 0)
                        )
                    )
                    if (parsedHourly.size >= 48) break
                }

                val dObj = json.getJSONObject("daily")
                val dTimes = dObj.getJSONArray("time")
                val dCodes = dObj.getJSONArray("weather_code")
                val dMax = dObj.getJSONArray("temperature_2m_max")
                val dMin = dObj.getJSONArray("temperature_2m_min")
                val dProb = dObj.getJSONArray("precipitation_probability_max")

                val dayParser = SimpleDateFormat("yyyy-MM-dd", Locale.JAPAN)
                val dowFmt = SimpleDateFormat("E", Locale.JAPAN)
                val parsedDaily = (0 until dTimes.length()).map { i ->
                    val raw = dTimes.getString(i)
                    val date = dayParser.parse(raw)
                    val dow = if (date != null) dowFmt.format(date) else ""
                    DailyEntry(
                        dateLabel = raw.substring(8, 10).trimStart('0').ifEmpty { "0" },
                        dayOfWeek = dow,
                        code = dCodes.optInt(i, 0),
                        maxTemp = dMax.optDouble(i, 0.0).roundToInt(),
                        minTemp = dMin.optDouble(i, 0.0).roundToInt(),
                        rainProb = dProb.optInt(i, 0)
                    )
                }

                runOnUiThread {
                    hourlyData = parsedHourly
                    dailyData = parsedDaily
                    statusText.text = "最終取得: ${SimpleDateFormat("HH:mm", Locale.JAPAN).format(System.currentTimeMillis())}（Open-Meteo）"
                    renderTable()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "取得に失敗しました。通信状態を確認して「更新」を押してください。"
                }
            }
        }
    }

    // ---------------------------------------------------------
    // 3. 設定画面（iOS設定アプリ風グループ化UI + ハイブリッド地点検索）
    // ---------------------------------------------------------
    private fun buildSettingsView(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(iosBg))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(40))
        }
        scroll.addView(root)

        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        val backBtn = TextView(this).apply {
            text = "‹ 予報"
            textSize = 17f
            setTextColor(Color.parseColor(iosBlue))
            setPadding(dp(2), dp(6), dp(12), dp(6))
            setOnClickListener {
                settingsView.visibility = View.GONE
                forecastView.visibility = View.VISIBLE
            }
        }
        navBar.addView(backBtn)
        root.addView(navBar)

        root.addView(TextView(this).apply {
            text = "設定"
            textSize = 30f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(4), 0, 0, dp(6))
        })

        // セクション1: 配置中ウィジェット個別設定
        root.addView(iosSectionHeader("配置中のウィジェット"))
        widgetListContainer = iosCardContainer()
        root.addView(widgetListContainer)
        root.addView(
            iosSectionFooter("行をタップすると、プレビューを見ながら図形・2色の分け方・対象期間・背景の形と半透明・天候別背景・曜日の点と色などを変更できます。")
        )

        // セクション2: 地点設定（ボタン押下時のみ検索・国内外ハイブリッド対応）
        root.addView(iosSectionHeader("地域（共通）"))
        val locCard = iosCardContainer()

        val locRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(13), dp(16), dp(13))
        }
        locRow.addView(TextView(this).apply {
            text = "現在の設定"
            textSize = 15f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        locStatus = TextView(this).apply {
            text = AppSettings.getLocName(this@MainActivity)
            textSize = 15f
            setTextColor(Color.parseColor(iosSubLabel))
        }
        locRow.addView(locStatus)
        locCard.addView(locRow)
        locCard.addView(iosDivider(16))

        val cityInput = EditText(this).apply {
            hint = "都市名を入力(例:千代田区 大阪市 NEW YORK)"
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#636366"))
            background = null
            setPadding(dp(16), dp(13), dp(16), dp(13))
            isSingleLine = true
        }
        cityInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (s?.toString()?.trim().isNullOrEmpty()) {
                    candidateContainer.removeAllViews()
                    candidateContainer.visibility = View.GONE
                }
            }
        })
        locCard.addView(cityInput)

        candidateContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#252528"))
        }
        locCard.addView(candidateContainer)
        locCard.addView(iosDivider(16))

        locCard.addView(iosActionRow("候補を検索する", iosBlue) {
            searchCityCandidates(cityInput.text.toString().trim(), cityInput)
        })

        root.addView(locCard)
        root.addView(
            iosSectionFooter("日本国内の住所・地名や海外の都市名を入力して「候補を検索する」を押すと候補が表示されます。タップした場所を予報表とすべてのウィジェットに設定します。")
        )

        // セクション3: 天気の色設定（基本6種＋高度な設定3種折りたたみ）
        root.addView(iosSectionHeader("天気の色（共通）"))
        val colorCard = iosCardContainer()
        val colorInputs = mutableMapOf<WeatherType, EditText>()

        fun buildColorRow(wt: WeatherType): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(10))
            }

            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                    rightMargin = dp(12)
                }
                background = circleBg(AppSettings.getColorInt(this@MainActivity, wt))
            }

            val label = TextView(this).apply {
                text = wt.label
                textSize = 15f
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val edit = EditText(this).apply {
                setText(AppSettings.getColorHex(this@MainActivity, wt))
                textSize = 14f
                setTextColor(Color.parseColor("#E5E5EA"))
                gravity = Gravity.END
                background = roundedBg(iosCardPressed, 8)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(dp(96), LinearLayout.LayoutParams.WRAP_CONTENT)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        val txt = s?.toString()?.trim() ?: return
                        runCatching {
                            val parsed = Color.parseColor(txt)
                            swatch.background = circleBg(parsed)
                        }
                    }
                })
            }

            colorInputs[wt] = edit
            row.addView(swatch)
            row.addView(label)
            row.addView(edit)
            return row
        }

        // 基本の6種（最初から表示）
        val basicTypes = WeatherType.basicTypes
        basicTypes.forEachIndexed { idx, wt ->
            colorCard.addView(buildColorRow(wt))
            if (idx < basicTypes.lastIndex) {
                colorCard.addView(iosDivider(50))
            }
        }

        // 高度な設定（霧・ひょう・その他）折りたたみ
        colorCard.addView(iosDivider(16))
        var isAdvancedExpanded = false
        val advancedColorContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val advancedTypes = WeatherType.advancedTypes
        advancedTypes.forEachIndexed { idx, wt ->
            advancedColorContainer.addView(buildColorRow(wt))
            if (idx < advancedTypes.lastIndex) {
                advancedColorContainer.addView(iosDivider(50))
            }
        }
        val toggleAdvancedRow = TextView(this).apply {
            text = "高度な設定（霧・ひょう・その他） ▼"
            textSize = 14f
            setTextColor(Color.parseColor(iosSubLabel))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                isAdvancedExpanded = !isAdvancedExpanded
                advancedColorContainer.visibility = if (isAdvancedExpanded) View.VISIBLE else View.GONE
                text = if (isAdvancedExpanded) {
                    "高度な設定を閉じる ▲"
                } else {
                    "高度な設定（霧・ひょう・その他） ▼"
                }
            }
        }
        colorCard.addView(toggleAdvancedRow)
        colorCard.addView(advancedColorContainer)

        colorCard.addView(iosDivider(16))
        colorCard.addView(iosActionRow("色設定を保存して更新", iosBlue, bold = true) {
            colorInputs.forEach { (wt, ed) ->
                AppSettings.saveColorHex(this@MainActivity, wt, ed.text.toString())
            }
            Widget1Provider.updateAll(this@MainActivity)
            Widget2Provider.updateAll(this@MainActivity)
            Widget3Provider.updateAll(this@MainActivity)
            WeatherWorker.runNow(this@MainActivity)
            fetchForecast()
            refreshWidgetList()
            Toast.makeText(this@MainActivity, "保存＆更新しました", Toast.LENGTH_SHORT).show()
        })

        root.addView(colorCard)
        root.addView(
            iosSectionFooter("# から始まる6桁のHEXカラーコード（例: #00A1D1）で指定できます。左の丸が見本色です。")
        )

        // セクション4: バックグラウンド更新
        root.addView(iosSectionHeader("バックグラウンド動作"))
        val systemCard = iosCardContainer()
        systemCard.addView(iosActionRow("バッテリー制限を解除する", iosBlue) {
            runCatching {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }.onFailure {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })
        root.addView(systemCard)
        root.addView(
            iosSectionFooter("アプリを閉じていてもウィジェットが自動で更新されるようにします。更新が止まりやすい場合は「制限なし」に設定してください。")
        )

        return scroll
    }

    private fun searchCityCandidates(query: String, cityInput: EditText) {
        if (query.isBlank()) {
            candidateContainer.removeAllViews()
            candidateContainer.visibility = View.GONE
            return
        }
        val mySeq = ++searchSeq
        thread {
            try {
                val q = URLEncoder.encode(query, "UTF-8")
                val list = mutableListOf<LocationCandidate>()

                // 1. まず国土地理院APIで日本国内を検索
                val gsiUrl = URL("https://msearch.gsi.go.jp/address-search/AddressSearch?q=$q")
                val gsiConn = (gsiUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val gsiText = gsiConn.inputStream.bufferedReader().readText()
                gsiConn.disconnect()

                val gsiArr = JSONArray(gsiText)
                val gsiLimit = minOf(gsiArr.length(), 10)
                for (i in 0 until gsiLimit) {
                    val item = gsiArr.getJSONObject(i)
                    val title = item.getJSONObject("properties").optString("title", "")
                    if (title.isBlank()) continue
                    val coords = item.getJSONObject("geometry").getJSONArray("coordinates")
                    list.add(
                        LocationCandidate(
                            name = title,
                            detail = "日本（国土地理院）",
                            lat = coords.getDouble(1),
                            lon = coords.getDouble(0)
                        )
                    )
                }

                // 2. 0件のときだけ Open-Meteo Geocoding API で海外都市を検索
                if (list.isEmpty()) {
                    val omUrl = URL(
                        "https://geocoding-api.open-meteo.com/v1/search?name=$q&count=10&language=ja&format=json"
                    )
                    val omConn = (omUrl.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    val omText = omConn.inputStream.bufferedReader().readText()
                    omConn.disconnect()

                    val omArr = JSONObject(omText).optJSONArray("results") ?: JSONArray()
                    for (i in 0 until omArr.length()) {
                        val item = omArr.getJSONObject(i)
                        val name = item.optString("name", "")
                        if (name.isBlank()) continue
                        val country = item.optString("country", "")
                        val admin1 = item.optString("admin1", "")
                        val detail = listOf(country, admin1).filter { it.isNotBlank() }.joinToString(" / ")
                        list.add(
                            LocationCandidate(
                                name = name,
                                detail = detail,
                                lat = item.getDouble("latitude"),
                                lon = item.getDouble("longitude")
                            )
                        )
                    }
                }

                runOnUiThread {
                    if (mySeq != searchSeq) return@runOnUiThread
                    renderLocationCandidates(list, cityInput)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (mySeq != searchSeq) return@runOnUiThread
                    candidateContainer.removeAllViews()
                    candidateContainer.visibility = View.VISIBLE
                    candidateContainer.addView(TextView(this).apply {
                        text = "候補の取得に失敗しました。通信状態を確認してください。"
                        textSize = 13f
                        setTextColor(Color.parseColor("#FF6E6E"))
                        setPadding(dp(16), dp(12), dp(16), dp(12))
                    })
                }
            }
        }
    }

    private fun renderLocationCandidates(list: List<LocationCandidate>, cityInput: EditText) {
        candidateContainer.removeAllViews()
        candidateContainer.visibility = View.VISIBLE

        if (list.isEmpty()) {
            candidateContainer.addView(TextView(this).apply {
                text = "候補が見つかりませんでした"
                textSize = 13f
                setTextColor(Color.parseColor(iosSubLabel))
                setPadding(dp(16), dp(12), dp(16), dp(12))
            })
            return
        }

        list.forEachIndexed { idx, c ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(11), dp(16), dp(11))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    AppSettings.saveLocation(this@MainActivity, c.lat, c.lon, c.name)
                    WeatherWorker.runNow(this@MainActivity)
                    locStatus.text = c.name
                    cityInput.setText("")
                    candidateContainer.removeAllViews()
                    candidateContainer.visibility = View.GONE
                    fetchForecast()
                    Toast.makeText(this@MainActivity, "${c.name} に設定しました", Toast.LENGTH_SHORT).show()
                }
            }
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = c.name
                textSize = 15f
                setTextColor(Color.WHITE)
            })
            if (c.detail.isNotBlank()) {
                textCol.addView(TextView(this).apply {
                    text = c.detail
                    textSize = 12f
                    setTextColor(Color.parseColor(iosSubLabel))
                    setPadding(0, dp(1), 0, 0)
                })
            }
            val chevron = TextView(this).apply {
                text = "選択"
                textSize = 12f
                setTextColor(Color.parseColor(iosBlue))
            }
            row.addView(textCol)
            row.addView(chevron)
            candidateContainer.addView(row)
            if (idx < list.lastIndex) {
                candidateContainer.addView(iosDivider(16))
            }
        }
    }

    // ---------------------------------------------------------
    // iOS風 UIヘルパー
    // ---------------------------------------------------------
    private fun iosSectionHeader(title: String): TextView =
        TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(Color.parseColor(iosHeaderText))
            setPadding(dp(16), dp(18), dp(16), dp(6))
        }

    private fun iosSectionFooter(description: String): TextView =
        TextView(this).apply {
            text = description
            textSize = 12f
            setTextColor(Color.parseColor(iosSubLabel))
            setPadding(dp(16), dp(6), dp(16), dp(2))
            setLineSpacing(dp(2).toFloat(), 1.0f)
        }

    private fun iosCardContainer(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(iosCard, 12)
        }

    private fun iosDivider(startInsetDp: Int): View =
        View(this).apply {
            setBackgroundColor(Color.parseColor(iosSeparator))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1
            ).apply {
                leftMargin = dp(startInsetDp)
            }
        }

    private fun iosActionRow(label: String, textColorHex: String, bold: Boolean = false, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.parseColor(textColorHex))
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun iosSpinner(items: List<String>, selected: Int): Spinner =
        Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
            setSelection(selected.coerceIn(0, items.lastIndex))
            background = roundedBg("#2C2C2E", 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            )
        }

    private fun smallHeaderButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.parseColor(iosBlue))
            setTypeface(typeface, Typeface.BOLD)
            background = roundedBg(iosCard, 10)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { onClick() }
        }

    private fun roundedBg(hex: String, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(hex))
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun circleBg(colorInt: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(colorInt)
            setStroke(dp(1), Color.parseColor("#48484A"))
        }

    private fun spaceW(widthDp: Int): View =
        View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}