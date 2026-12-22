package com.example.weatherreport

import android.content.Context
import android.graphics.*
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object ShapeRenderer {

    fun drawSingleShape(
        shape: ShapeType,
        firstColor: Int,
        secondColor: Int = firstColor,
        splitStyle: SplitStyle = SplitStyle.SINGLE,
        sizePx: Int = 256,
        customPoints: List<Pair<Float, Float>> = emptyList()
    ): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawShapeOnCanvas(
            canvas, sizePx / 2f, sizePx / 2f, sizePx * 0.42f,
            shape, firstColor, secondColor, splitStyle,
            customPoints = customPoints
        )
        return bmp
    }

    fun drawWidget2Bitmap(
        ctx: Context,
        primaryPair: Pair<WeatherType, WeatherType>,
        dailyPairs: List<Pair<WeatherType, WeatherType>>,
        widgetId: Int = 0
    ): Bitmap {
        return drawWidget2Custom(
            ctx = ctx,
            primaryPair = primaryPair,
            dailyPairs = dailyPairs,
            days = AppSettings.getW2Days(ctx, widgetId),
            shape = AppSettings.getShape(ctx, widgetId),
            split = AppSettings.getSplitStyle(ctx, widgetId),
            style = AppSettings.getW2Style(ctx, widgetId),
            ori = AppSettings.getW2Orientation(ctx, widgetId),
            bgMode = AppSettings.getBgMode(ctx, widgetId),
            bgCustomHex = AppSettings.getBgCustomHex(ctx, widgetId),
            bgAlphaPercent = AppSettings.getBgAlphaPercent(ctx, widgetId),
            bgShape = AppSettings.getBgShape(ctx, widgetId),
            bgShapeByWeatherEnabled = AppSettings.getBgShapeByWeatherEnabled(ctx, widgetId),
            bgShapesByWeather = AppSettings.getBgShapesWeatherMap(ctx, widgetId),
            customPoints = AppSettings.getCustomShapePoints(ctx, widgetId),
            dotEnabled = AppSettings.getW2DotEnabled(ctx, widgetId),
            dotDays = AppSettings.getW2DotDays(ctx, widgetId),
            dotDayColors = AppSettings.getW2DotColorsMap(ctx, widgetId)
        )
    }

    fun drawWidget2Custom(
        ctx: Context,
        primaryPair: Pair<WeatherType, WeatherType>,
        dailyPairs: List<Pair<WeatherType, WeatherType>>,
        days: Int,
        shape: ShapeType,
        split: SplitStyle,
        style: Widget2Style,
        ori: OrientationMode,
        bgMode: BgMode,
        bgCustomHex: String,
        bgAlphaPercent: Int = 100,
        bgShape: BgShape = BgShape.ROUNDED_RECT,
        bgShapeByWeatherEnabled: Boolean = false,
        bgShapesByWeather: Map<WeatherType, BgShape> = emptyMap(),
        customPoints: List<Pair<Float, Float>> = emptyList(),
        dotEnabled: Boolean = false,
        dotDays: Set<Int> = emptySet(),
        dotDayColors: Map<Int, Int> = emptyMap(),
        targetAspect: Float = 0f
    ): Bitmap {
        val shownDays = dailyPairs.take(days.coerceIn(1, 7))
        val primaryDominant = WeatherEvaluator.pickDominant(listOf(primaryPair.first, primaryPair.second))
        val todayDominant = shownDays.firstOrNull()?.let {
            WeatherEvaluator.pickDominant(listOf(it.first, it.second))
        } ?: primaryDominant

        val cell = 110
        val pad = 34
        val dotSpace = if (dotEnabled && dotDays.isNotEmpty()) 18 else 0
        val totalSlots = shownDays.size
        val baseWidth = if (ori == OrientationMode.HORIZONTAL) totalSlots * cell + pad * 2 else cell + pad * 2
        val baseHeight = if (ori == OrientationMode.VERTICAL) {
            totalSlots * (cell + dotSpace) + pad * 2
        } else {
            cell + pad * 2 + dotSpace
        }

        val width = if (ori == OrientationMode.HORIZONTAL && targetAspect > 0f) {
            max(baseWidth, (baseHeight / targetAspect).toInt())
        } else {
            baseWidth
        }
        val height = if (ori == OrientationMode.VERTICAL && targetAspect > 0f) {
            max(baseHeight, (baseWidth * targetAspect).toInt())
        } else {
            baseHeight
        }

        val slotWidth = if (ori == OrientationMode.HORIZONTAL && totalSlots > 0) {
            (width - pad * 2).toFloat() / totalSlots
        } else {
            cell.toFloat()
        }
        val slotHeight = if (ori == OrientationMode.VERTICAL && totalSlots > 0) {
            (height - pad * 2).toFloat() / totalSlots
        } else {
            (cell + dotSpace).toFloat()
        }

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val baseBgColor = when (bgMode) {
            BgMode.TRANSPARENT -> Color.TRANSPARENT
            BgMode.TRANSLUCENT -> AppSettings.parseColorSafe(bgCustomHex, "#121212")
            BgMode.FOLLOW_WEATHER -> AppSettings.getColorInt(ctx, AppSettings.getCachedCurrent(ctx))
            BgMode.TODAY -> AppSettings.getColorInt(ctx, todayDominant)
            BgMode.CUSTOM -> AppSettings.parseColorSafe(bgCustomHex, "#121212")
        }

        val activeBgShape = if (bgShapeByWeatherEnabled) {
            val refWeather = when (bgMode) {
                BgMode.FOLLOW_WEATHER -> AppSettings.getCachedCurrent(ctx)
                BgMode.TODAY -> todayDominant
                else -> primaryDominant
            }
            bgShapesByWeather[refWeather] ?: AppSettings.defaultBgShapeForWeather(refWeather)
        } else {
            bgShape
        }

        if (baseBgColor != Color.TRANSPARENT) {
            val alpha255 = (bgAlphaPercent.coerceIn(10, 100) * 255 / 100)
            val finalBgColor = Color.argb(
                alpha255,
                Color.red(baseBgColor),
                Color.green(baseBgColor),
                Color.blue(baseBgColor)
            )
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = finalBgColor
                this.style = Paint.Style.FILL
            }
            val bgPath = buildBgShapePath(
                width = width.toFloat(),
                height = height.toFloat(),
                totalSlots = totalSlots,
                pad = pad.toFloat(),
                slotWidth = slotWidth,
                slotHeight = slotHeight,
                ori = ori,
                bgShape = activeBgShape
            )
            canvas.drawPath(bgPath, bgPaint)
        }

        val isWeatherBg = bgMode == BgMode.FOLLOW_WEATHER || bgMode == BgMode.TODAY
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
        }

        for (i in 0 until totalSlots) {
            val cx = if (ori == OrientationMode.HORIZONTAL) {
                pad + i * slotWidth + slotWidth / 2f
            } else {
                width / 2f
            }
            val cy = if (ori == OrientationMode.VERTICAL) {
                pad + i * slotHeight + slotHeight / 2f
            } else {
                pad + cell / 2f
            }

            val pair = shownDays[i]
            drawShapeOnCanvas(
                canvas, cx, cy, cell * 0.34f, shape,
                AppSettings.getColorInt(ctx, pair.first),
                AppSettings.getColorInt(ctx, pair.second),
                split,
                strokeIfSame = isWeatherBg,
                customPoints = customPoints
            )
            if (dotEnabled) {
                val calDay = dayOfWeekForOffset(i)
                if (dotDays.contains(calDay)) {
                    dotPaint.color = dotDayColors[calDay]
                        ?: Color.parseColor(AppSettings.defaultDotColorHex(calDay))
                    canvas.drawCircle(cx, cy + cell * 0.45f + 2f, 7f, dotPaint)
                }
            }
        }
        return bmp
    }

    private fun buildBgShapePath(
        width: Float,
        height: Float,
        totalSlots: Int,
        pad: Float,
        slotWidth: Float,
        slotHeight: Float,
        ori: OrientationMode,
        bgShape: BgShape
    ): Path {
        val path = Path()
        when (bgShape) {
            BgShape.ROUNDED_RECT -> {
                path.addRoundRect(RectF(0f, 0f, width, height), 40f, 40f, Path.Direction.CW)
            }
            BgShape.PILL -> {
                val r = min(width, height) / 2f
                path.addRoundRect(RectF(0f, 0f, width, height), r, r, Path.Direction.CW)
            }
            BgShape.CLOUD -> {
                if (ori == OrientationMode.HORIZONTAL) {
                    val puffs = listOf(
                        Triple(0.08f, 0.44f, 0.33f),
                        Triple(0.20f, 0.36f, 0.33f),
                        Triple(0.35f, 0.35f, 0.32f),
                        Triple(0.50f, 0.34f, 0.32f),
                        Triple(0.66f, 0.36f, 0.32f),
                        Triple(0.80f, 0.35f, 0.33f),
                        Triple(0.92f, 0.45f, 0.33f),
                        Triple(0.11f, 0.67f, 0.30f),
                        Triple(0.24f, 0.72f, 0.25f),
                        Triple(0.38f, 0.68f, 0.31f),
                        Triple(0.55f, 0.74f, 0.24f),
                        Triple(0.69f, 0.69f, 0.29f),
                        Triple(0.85f, 0.71f, 0.27f)
                    )
                    for ((fx, fy, fr) in puffs) {
                        val r = min(height * fr, width * 0.25f)
                        path.addCircle(width * fx, height * fy, r, Path.Direction.CW)
                    }
                    path.addRoundRect(
                        RectF(width * 0.05f, height * 0.24f, width * 0.95f, height * 0.80f),
                        height * 0.28f, height * 0.28f, Path.Direction.CW
                    )
                } else {
                    val puffs = listOf(
                        Triple(0.44f, 0.08f, 0.33f),
                        Triple(0.36f, 0.20f, 0.33f),
                        Triple(0.35f, 0.35f, 0.32f),
                        Triple(0.34f, 0.50f, 0.32f),
                        Triple(0.36f, 0.66f, 0.32f),
                        Triple(0.35f, 0.80f, 0.33f),
                        Triple(0.45f, 0.92f, 0.33f),
                        Triple(0.67f, 0.11f, 0.30f),
                        Triple(0.72f, 0.24f, 0.25f),
                        Triple(0.68f, 0.38f, 0.31f),
                        Triple(0.74f, 0.55f, 0.24f),
                        Triple(0.69f, 0.69f, 0.29f),
                        Triple(0.71f, 0.85f, 0.27f)
                    )
                    for ((fx, fy, fr) in puffs) {
                        val r = min(width * fr, height * 0.25f)
                        path.addCircle(width * fx, height * fy, r, Path.Direction.CW)
                    }
                    path.addRoundRect(
                        RectF(width * 0.24f, height * 0.05f, width * 0.80f, height * 0.95f),
                        width * 0.28f, width * 0.28f, Path.Direction.CW
                    )
                }
            }
            BgShape.ZIGZAG -> {
                val amp = 14f
                val tooth = 36f
                val topY = amp
                val bottomY = height - amp
                val leftX = amp
                val rightX = width - amp

                val hCount = max(4, ((rightX - leftX) / tooth).toInt() * 2)
                val hStep = (rightX - leftX) / hCount
                path.moveTo(leftX, topY)
                for (i in 1..hCount) {
                    val x = leftX + i * hStep
                    val y = if (i % 2 == 1) 0f else topY
                    path.lineTo(x, y)
                }
                val vCount = max(2, ((bottomY - topY) / tooth).toInt() * 2)
                val vStep = (bottomY - topY) / vCount
                for (i in 1..vCount) {
                    val x = if (i % 2 == 1) width else rightX
                    val y = topY + i * vStep
                    path.lineTo(x, y)
                }
                for (i in hCount - 1 downTo 0) {
                    val x = leftX + i * hStep
                    val y = if (i % 2 == 1) height else bottomY
                    path.lineTo(x, y)
                }
                for (i in vCount - 1 downTo 0) {
                    val x = if (i % 2 == 1) 0f else leftX
                    val y = topY + i * vStep
                    path.lineTo(x, y)
                }
                path.close()
            }
            BgShape.CIRCLES -> {
                val step = if (ori == OrientationMode.HORIZONTAL) slotWidth else slotHeight
                val maxR = min(step * 0.65f, min(width, height) * 0.49f)
                for (i in 0 until totalSlots) {
                    val cx = if (ori == OrientationMode.HORIZONTAL) {
                        pad + i * slotWidth + slotWidth / 2f
                    } else {
                        width / 2f
                    }
                    val cy = if (ori == OrientationMode.VERTICAL) {
                        pad + i * slotHeight + slotHeight / 2f
                    } else {
                        height / 2f
                    }
                    path.addCircle(cx, cy, maxR, Path.Direction.CW)
                }
            }
            BgShape.WAVE -> {
                val amp = 12f
                val waveLen = 72f
                val inset = amp
                val hCount = max(2, ((width - inset * 2) / waveLen).toInt())
                val hStep = (width - inset * 2) / hCount
                path.moveTo(inset, inset)
                for (i in 0 until hCount) {
                    val x1 = inset + i * hStep + hStep / 2f
                    val x2 = inset + (i + 1) * hStep
                    val yCtrl = if (i % 2 == 0) 0f else amp * 2f
                    path.quadTo(x1, yCtrl, x2, inset)
                }
                path.lineTo(width - inset, height - inset)
                for (i in hCount - 1 downTo 0) {
                    val x1 = inset + i * hStep + hStep / 2f
                    val x2 = inset + i * hStep
                    val yCtrl = if (i % 2 == 0) height else height - amp * 2f
                    path.quadTo(x1, yCtrl, x2, height - inset)
                }
                path.close()
            }
        }
        return path
    }

    private fun dayOfWeekForOffset(dayOffset: Int): Int {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        return cal.get(Calendar.DAY_OF_WEEK)
    }

    private fun buildShapePath(
        cx: Float,
        cy: Float,
        r: Float,
        shape: ShapeType,
        customPoints: List<Pair<Float, Float>> = emptyList()
    ): Path {
        val path = Path()
        when (shape) {
            ShapeType.CIRCLE -> path.addCircle(cx, cy, r, Path.Direction.CW)
            ShapeType.SQUARE -> path.addRect(cx - r, cy - r, cx + r, cy + r, Path.Direction.CW)
            ShapeType.ROUNDED_SQUARE -> path.addRoundRect(
                RectF(cx - r, cy - r, cx + r, cy + r), r * 0.35f, r * 0.35f, Path.Direction.CW
            )
            ShapeType.TRIANGLE -> {
                path.moveTo(cx, cy - r)
                path.lineTo(cx + r, cy + r * 0.85f)
                path.lineTo(cx - r, cy + r * 0.85f)
                path.close()
            }
            ShapeType.DIAMOND -> {
                path.moveTo(cx, cy - r)
                path.lineTo(cx + r, cy)
                path.lineTo(cx, cy + r)
                path.lineTo(cx - r, cy)
                path.close()
            }
            ShapeType.HEXAGON -> {
                for (i in 0 until 6) {
                    val angle = Math.toRadians((60 * i - 30).toDouble())
                    val x = (cx + r * cos(angle)).toFloat()
                    val y = (cy + r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            ShapeType.STAR -> {
                val innerR = r * 0.44f
                for (i in 0 until 10) {
                    val rad = if (i % 2 == 0) r else innerR
                    val angle = Math.toRadians((i * 36 - 90).toDouble())
                    val x = (cx + rad * cos(angle)).toFloat()
                    val y = (cy + rad * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            ShapeType.CAT -> {
                path.moveTo(cx - r * 0.28f, cy - r * 0.48f)
                path.quadTo(cx, cy - r * 0.56f, cx + r * 0.28f, cy - r * 0.48f)
                path.quadTo(cx + r * 0.56f, cy - r * 0.72f, cx + r * 0.76f, cy - r * 0.88f)
                path.quadTo(cx + r * 0.84f, cy - r * 0.56f, cx + r * 0.74f, cy - r * 0.14f)
                path.cubicTo(
                    cx + r * 0.96f, cy + r * 0.16f,
                    cx + r * 0.84f, cy + r * 0.86f,
                    cx, cy + r * 0.86f
                )
                path.cubicTo(
                    cx - r * 0.84f, cy + r * 0.86f,
                    cx - r * 0.96f, cy + r * 0.16f,
                    cx - r * 0.74f, cy - r * 0.14f
                )
                path.quadTo(cx - r * 0.84f, cy - r * 0.56f, cx - r * 0.76f, cy - r * 0.88f)
                path.quadTo(cx - r * 0.56f, cy - r * 0.72f, cx - r * 0.28f, cy - r * 0.48f)
                path.close()
            }
            ShapeType.X_MARK -> {
                val w = r * 0.92f
                val h = r * 0.96f
                val t = r * 0.28f
                val m = r * 0.20f
                path.moveTo(cx - w, cy - h)
                path.lineTo(cx - w + t * 1.45f, cy - h)
                path.lineTo(cx, cy - m)
                path.lineTo(cx + w - t * 1.45f, cy - h)
                path.lineTo(cx + w, cy - h)
                path.lineTo(cx + t * 1.05f, cy)
                path.lineTo(cx + w, cy + h)
                path.lineTo(cx + w - t * 1.45f, cy + h)
                path.lineTo(cx, cy + m)
                path.lineTo(cx - w + t * 1.45f, cy + h)
                path.lineTo(cx - w, cy + h)
                path.lineTo(cx - t * 1.05f, cy)
                path.close()
            }
            ShapeType.FLOWER -> {
                val petalDist = r * 0.48f
                val petalR = r * 0.40f
                val union = Path().apply {
                    addCircle(cx, cy, r * 0.40f, Path.Direction.CW)
                }
                for (i in 0 until 5) {
                    val angle = Math.toRadians((i * 72 - 90).toDouble())
                    val px = (cx + petalDist * cos(angle)).toFloat()
                    val py = (cy + petalDist * sin(angle)).toFloat()
                    val petal = Path().apply {
                        addCircle(px, py, petalR, Path.Direction.CW)
                    }
                    union.op(petal, Path.Op.UNION)
                }
                path.set(union)
            }
            ShapeType.HEART -> {
                path.moveTo(cx, cy - r * 0.36f)
                path.cubicTo(
                    cx + r * 0.56f, cy - r * 1.08f,
                    cx + r * 1.48f, cy - r * 0.18f,
                    cx, cy + r * 0.86f
                )
                path.cubicTo(
                    cx - r * 1.48f, cy - r * 0.18f,
                    cx - r * 0.56f, cy - r * 1.08f,
                    cx, cy - r * 0.36f
                )
                path.close()
            }
            ShapeType.SPARKLE -> {
                val c = r * 0.16f
                path.moveTo(cx, cy - r)
                path.quadTo(cx + c, cy - c, cx + r, cy)
                path.quadTo(cx + c, cy + c, cx, cy + r)
                path.quadTo(cx - c, cy + c, cx - r, cy)
                path.quadTo(cx - c, cy - c, cx, cy - r)
                path.close()
            }
            ShapeType.SHEEP -> {
                // 各パーツをUNIONで結合して内側の線を消す
                val union = Path().apply {
                    addOval(
                        RectF(cx - r * 0.68f, cy - r * 0.54f, cx + r * 0.68f, cy + r * 0.62f),
                        Path.Direction.CW
                    )
                }
                val puffAngles = listOf(-150, -108, -72, -30, 30, 72, 108, 150)
                for (deg in puffAngles) {
                    val rad = Math.toRadians(deg.toDouble())
                    val px = (cx + r * 0.54f * cos(rad)).toFloat()
                    val py = (cy + r * 0.48f * sin(rad)).toFloat()
                    val puff = Path().apply {
                        addCircle(px, py, r * 0.30f, Path.Direction.CW)
                    }
                    union.op(puff, Path.Op.UNION)
                }
                // 左右のたれ耳
                val leftEar = Path().apply {
                    addOval(
                        RectF(cx - r * 0.98f, cy - r * 0.22f, cx - r * 0.54f, cy + r * 0.12f),
                        Path.Direction.CW
                    )
                }
                val rightEar = Path().apply {
                    addOval(
                        RectF(cx + r * 0.54f, cy - r * 0.22f, cx + r * 0.98f, cy + r * 0.12f),
                        Path.Direction.CW
                    )
                }
                union.op(leftEar, Path.Op.UNION)
                union.op(rightEar, Path.Op.UNION)
                path.set(union)
            }
            ShapeType.WOLF -> {
                path.moveTo(cx, cy - r * 0.54f)
                // 右側
                path.lineTo(cx + r * 0.26f, cy - r * 0.52f)
                path.lineTo(cx + r * 0.62f, cy - r * 0.96f)
                path.lineTo(cx + r * 0.72f, cy - r * 0.34f)
                path.lineTo(cx + r * 0.64f, cy - r * 0.08f)
                path.lineTo(cx + r * 0.96f, cy + r * 0.14f)
                path.lineTo(cx + r * 0.62f, cy + r * 0.34f)
                path.lineTo(cx + r * 0.72f, cy + r * 0.50f)
                // 顎先（中央下）
                path.lineTo(cx, cy + r * 0.94f)
                // 左側（対称）
                path.lineTo(cx - r * 0.72f, cy + r * 0.50f)
                path.lineTo(cx - r * 0.62f, cy + r * 0.34f)
                path.lineTo(cx - r * 0.96f, cy + r * 0.14f)
                path.lineTo(cx - r * 0.64f, cy - r * 0.08f)
                path.lineTo(cx - r * 0.72f, cy - r * 0.34f)
                path.lineTo(cx - r * 0.62f, cy - r * 0.96f)
                path.lineTo(cx - r * 0.26f, cy - r * 0.52f)
                path.close()
            }
            ShapeType.CUSTOM -> {
                if (customPoints.size >= 3) {
                    customPoints.forEachIndexed { idx, (nx, ny) ->
                        val px = cx + nx * r
                        val py = cy + ny * r
                        if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                } else {
                    path.addCircle(cx, cy, r, Path.Direction.CW)
                }
            }
        }
        return path
    }

    private fun buildSecondHalfPath(cx: Float, cy: Float, r: Float, splitStyle: SplitStyle): Path {
        val m = r * 1.5f
        val path = Path()
        when (splitStyle) {
            SplitStyle.VERTICAL -> {
                path.addRect(cx, cy - m, cx + m, cy + m, Path.Direction.CW)
            }
            SplitStyle.HORIZONTAL -> {
                path.addRect(cx - m, cy, cx + m, cy + m, Path.Direction.CW)
            }
            SplitStyle.DIAGONAL -> {
                path.moveTo(cx - m, cy + m)
                path.lineTo(cx + m, cy - m)
                path.lineTo(cx + m, cy + m)
                path.close()
            }
            SplitStyle.YIN_YANG -> {
                val top = cy - r
                val bottom = cy + r
                val halfR = r / 2f
                path.moveTo(cx, cy - m)
                path.lineTo(cx, top)
                path.arcTo(RectF(cx - halfR, top, cx + halfR, cy), -90f, 180f, false)
                path.arcTo(RectF(cx - halfR, cy, cx + halfR, bottom), -90f, -180f, false)
                path.lineTo(cx, cy + m)
                path.lineTo(cx + m, cy + m)
                path.lineTo(cx + m, cy - m)
                path.close()
            }
            SplitStyle.WAVE -> {
                val amp = r * 0.26f
                path.moveTo(cx, cy - m)
                path.cubicTo(
                    cx + amp * 1.8f, cy - r * 0.55f,
                    cx - amp * 1.8f, cy + r * 0.55f,
                    cx, cy + m
                )
                path.lineTo(cx + m, cy + m)
                path.lineTo(cx + m, cy - m)
                path.close()
            }
            SplitStyle.SINGLE -> {}
        }
        return path
    }

    private fun drawShapeOnCanvas(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        shape: ShapeType,
        firstColor: Int,
        secondColor: Int,
        splitStyle: SplitStyle,
        strokeIfSame: Boolean = false,
        customPoints: List<Pair<Float, Float>> = emptyList()
    ) {
        val shapePath = buildShapePath(cx, cy, r, shape, customPoints)
        val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = firstColor
            style = Paint.Style.FILL
        }

        if (splitStyle == SplitStyle.SINGLE || firstColor == secondColor) {
            canvas.drawPath(shapePath, p1)
        } else {
            val saveCount = canvas.save()
            canvas.clipPath(shapePath)
            canvas.drawRect(cx - r * 1.5f, cy - r * 1.5f, cx + r * 1.5f, cy + r * 1.5f, p1)

            val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = secondColor
                style = Paint.Style.FILL
            }
            val secondPath = buildSecondHalfPath(cx, cy, r, splitStyle)
            canvas.drawPath(secondPath, p2)
            canvas.restoreToCount(saveCount)
        }

        if (strokeIfSame) {
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(140, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }
            canvas.drawPath(shapePath, border)
        }
    }
}