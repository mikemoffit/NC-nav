package com.mikemoffit.ncnav.car

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import kotlin.math.max

/**
 * Draws the Night City map onto the Android Auto map surface.
 *
 * This is a straight port of the HTML concept's SVG map (same 1280x720
 * virtual coordinate space, same seeded layout) rendered with Canvas at
 * ~30 fps: animated route dashes, pulsing position chevron, blinking
 * destination marker, scanlines, vignette and a periodic glitch shift.
 * Scroll/scale surface gestures pan and zoom the camera.
 */
class MapRenderer(
    private val carContext: CarContext,
    private val sim: NavSimulator,
) : SurfaceCallback {

    private companion object {
        const val MAP_W = 1280f
        const val MAP_H = 720f
        const val FRAME_MS = 33L

        val V_STREETS = floatArrayOf(120f, 320f, 470f, 610f, 760f, 880f, 1020f, 1170f)
        val H_STREETS = floatArrayOf(90f, 240f, 420f, 500f, 600f)

        const val BG = 0xFF050709.toInt()
        const val YELLOW = 0xFFFCEE0A.toInt()
        const val CYAN = 0xFF5EF6FF.toInt()
        const val RED = 0xFFFF003C.toInt()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var surfaceContainer: SurfaceContainer? = null
    private var visibleArea: Rect? = null

    private var panX = 0f
    private var panY = 0f
    private var zoom = 1f

    private val frame = object : Runnable {
        override fun run() {
            drawFrame()
            handler.postDelayed(this, FRAME_MS)
        }
    }

    // ---- prebuilt geometry (deterministic, same LCG as the concept) ----

    private class Block(val path: Path, val bright: Boolean)

    private val blocks = ArrayList<Block>()
    private val highway = Path()
    private val routePath = Path()
    private val districts = listOf(
        Triple("WATSON", 250f, 180f),
        Triple("CORPO PLAZA", 800f, 330f),
        Triple("JAPANTOWN", 1020f, 560f),
        Triple("HEYWOOD", 520f, 645f),
    )
    private val pois = listOf(
        Triple("MEGABUILDING H10", 210f, 300f),
        Triple("RIPPERDOC", 930f, 480f),
        Triple("DROP POINT", 480f, 560f),
        Triple("NETRUNNER DEN", 1080f, 210f),
    )

    // ---- paints ----

    private val gridPaint = Paint().apply {
        color = Color.argb(13, 94, 246, 255); strokeWidth = 1f; style = Paint.Style.STROKE
    }
    private val blockFillDim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(8, 232, 247, 249); style = Paint.Style.FILL
    }
    private val blockFillBright = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(15, 94, 246, 255); style = Paint.Style.FILL
    }
    private val blockStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(26, 94, 246, 255); style = Paint.Style.STROKE; strokeWidth = 1f
    }
    private val streetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(56, 94, 246, 255); strokeWidth = 2f; style = Paint.Style.STROKE
    }
    private val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 94, 246, 255); strokeWidth = 4f; style = Paint.Style.STROKE
    }
    private val highwayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(102, 94, 246, 255); strokeWidth = 8f; style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(26f, 8f), 0f)
    }
    private val districtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(41, 94, 246, 255); textSize = 26f; textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.55f
    }
    private val poiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 252, 238, 10); textSize = 11f
        typeface = Typeface.MONOSPACE; letterSpacing = 0.12f
    }
    private val poiMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 252, 238, 10); style = Paint.Style.STROKE; strokeWidth = 1.5f
    }
    private val routeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = YELLOW; alpha = 40; strokeWidth = 12f
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER
    }
    private val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = YELLOW; strokeWidth = 5f; style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER
    }
    private val routeDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(217, 5, 7, 9); strokeWidth = 2f; style = Paint.Style.STROKE
    }
    private val chevronFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CYAN; style = Paint.Style.FILL }
    private val chevronStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A0C0E.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CYAN; style = Paint.Style.STROKE }
    private val orbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 94, 246, 255); style = Paint.Style.STROKE; strokeWidth = 1f
        pathEffect = DashPathEffect(floatArrayOf(3f, 5f), 0f)
    }
    private val destStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = YELLOW; style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val destFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(38, 252, 238, 10); style = Paint.Style.FILL
    }
    private val destCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = YELLOW; style = Paint.Style.FILL }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = YELLOW; style = Paint.Style.STROKE; strokeWidth = 2f; alpha = 230
    }
    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 94, 246, 255); typeface = Typeface.MONOSPACE; letterSpacing = 0.25f
    }
    private val speedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE8F7F9.toInt(); typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val speedPanelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(225, 8, 12, 16); style = Paint.Style.FILL
    }
    private val speedPanelBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 94, 246, 255); style = Paint.Style.STROKE; strokeWidth = 1f
    }
    private var scanlinePaint: Paint? = null
    private var vignettePaint: Paint? = null
    private var vignetteSize: PointF? = null

    private val scratchPath = Path()

    init {
        buildGeometry()
    }

    private fun buildGeometry() {
        var seed = 2077L
        fun rand(): Float {
            seed = seed * 16807L % 2147483647L
            return seed.toFloat() / 2147483647f
        }

        for (i in 0 until V_STREETS.size - 1) {
            for (j in 0 until H_STREETS.size - 1) {
                if (rand() < 0.18f) continue
                val pad = 12f
                val x = V_STREETS[i] + pad
                val y = H_STREETS[j] + pad
                val w = V_STREETS[i + 1] - V_STREETS[i] - pad * 2
                val h = H_STREETS[j + 1] - H_STREETS[j] - pad * 2
                if (w < 24f || h < 24f) continue
                val c = 8f
                val p = Path().apply {
                    moveTo(x + c, y)
                    lineTo(x + w, y)
                    lineTo(x + w, y + h - c)
                    lineTo(x + w - c, y + h)
                    lineTo(x, y + h)
                    lineTo(x, y + c)
                    close()
                }
                blocks.add(Block(p, rand() < 0.25f))
            }
        }

        highway.moveTo(-20f, 690f)
        highway.cubicTo(300f, 650f, 520f, 560f, 700f, 380f)
        highway.cubicTo(880f, 200f, 1080f, 120f, 1320f, 60f)

        val route = NavSimulator.ROUTE
        routePath.moveTo(route[0].x, route[0].y)
        for (k in 1 until route.size) routePath.lineTo(route[k].x, route[k].y)
    }

    // ---- SurfaceCallback ----

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        surfaceContainer = container
        handler.removeCallbacks(frame)
        handler.post(frame)
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        handler.removeCallbacks(frame)
        surfaceContainer = null
    }

    override fun onVisibleAreaChanged(area: Rect) {
        visibleArea = area
    }

    override fun onStableAreaChanged(area: Rect) {
        if (visibleArea == null) visibleArea = area
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        panX -= distanceX
        panY -= distanceY
        clampPan()
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        zoom = (zoom * scaleFactor).coerceIn(0.6f, 2.5f)
        clampPan()
    }

    fun resetCamera() {
        panX = 0f
        panY = 0f
        zoom = 1f
    }

    fun attach() {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
    }

    fun detach() {
        handler.removeCallbacks(frame)
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
    }

    private fun clampPan() {
        val c = surfaceContainer ?: return
        val limitX = c.width * 0.6f * zoom
        val limitY = c.height * 0.6f * zoom
        panX = panX.coerceIn(-limitX, limitX)
        panY = panY.coerceIn(-limitY, limitY)
    }

    // ---- rendering ----

    private fun drawFrame() {
        val container = surfaceContainer ?: return
        val surface = container.surface ?: return
        if (!surface.isValid) return
        val canvas: Canvas = try {
            surface.lockHardwareCanvas()
        } catch (e: Exception) {
            return
        }
        try {
            render(canvas, container.width.toFloat(), container.height.toFloat())
        } finally {
            try {
                surface.unlockCanvasAndPost(canvas)
            } catch (ignored: Exception) {
            }
        }
    }

    private fun render(canvas: Canvas, w: Float, h: Float) {
        val t = SystemClock.uptimeMillis()

        canvas.drawColor(BG)

        canvas.save()

        // Periodic glitch: brief horizontal jolt every ~7 s.
        val glitchT = t % 7000L
        if (glitchT < 140L) {
            val dir = if ((glitchT / 45L) % 2L == 0L) 1f else -1f
            canvas.translate(dir * 5f, dir * -2f)
        }

        // Camera: cover-fill the 1280x720 map, then user pan/zoom.
        val scale = max(w / MAP_W, h / MAP_H) * zoom
        canvas.translate(w / 2f + panX, h / 2f + panY)
        canvas.scale(scale, scale)
        canvas.translate(-MAP_W / 2f, -MAP_H / 2f)

        drawCity(canvas)
        drawRoute(canvas, t)
        drawTurnBrackets(canvas)
        drawDestination(canvas, t)
        drawVehicle(canvas, t)

        canvas.restore()

        drawHudChrome(canvas, w, h)
        drawScanlines(canvas, w, h)
        drawVignette(canvas, w, h)
    }

    private fun drawCity(canvas: Canvas) {
        var x = 0f
        while (x <= MAP_W) {
            canvas.drawLine(x, 0f, x, MAP_H, gridPaint); x += 40f
        }
        var y = 0f
        while (y <= MAP_H) {
            canvas.drawLine(0f, y, MAP_W, y, gridPaint); y += 40f
        }

        for (b in blocks) {
            canvas.drawPath(b.path, if (b.bright) blockFillBright else blockFillDim)
            canvas.drawPath(b.path, blockStroke)
        }

        for (sx in V_STREETS) canvas.drawLine(sx, 0f, sx, MAP_H, streetPaint)
        for (sy in H_STREETS) canvas.drawLine(0f, sy, MAP_W, sy, streetPaint)

        canvas.drawLine(610f, 0f, 610f, MAP_H, majorPaint)
        canvas.drawLine(0f, 420f, MAP_W, 420f, majorPaint)
        canvas.drawPath(highway, highwayPaint)

        for ((name, dx, dy) in districts) canvas.drawText(name, dx, dy, districtPaint)

        for ((name, px, py) in pois) {
            canvas.save()
            canvas.rotate(45f, px, py)
            canvas.drawRect(px - 4f, py - 4f, px + 4f, py + 4f, poiMarkPaint)
            canvas.restore()
            canvas.drawText(name, px + 10f, py + 4f, poiLabelPaint)
        }
    }

    private fun drawRoute(canvas: Canvas, t: Long) {
        canvas.drawPath(routePath, routeGlowPaint)
        canvas.drawPath(routePath, routePaint)
        routeDashPaint.pathEffect = DashPathEffect(floatArrayOf(4f, 14f), -(t % 1200L) / 1200f * 18f)
        canvas.drawPath(routePath, routeDashPaint)
    }

    private fun drawTurnBrackets(canvas: Canvas) {
        val p = sim.nextTurnPoint()
        val b = 14f
        val s = 6f
        scratchPath.reset()
        scratchPath.moveTo(p.x - b, p.y - b + s); scratchPath.lineTo(p.x - b, p.y - b); scratchPath.lineTo(p.x - b + s, p.y - b)
        scratchPath.moveTo(p.x + b - s, p.y - b); scratchPath.lineTo(p.x + b, p.y - b); scratchPath.lineTo(p.x + b, p.y - b + s)
        scratchPath.moveTo(p.x + b, p.y + b - s); scratchPath.lineTo(p.x + b, p.y + b); scratchPath.lineTo(p.x + b - s, p.y + b)
        scratchPath.moveTo(p.x - b + s, p.y + b); scratchPath.lineTo(p.x - b, p.y + b); scratchPath.lineTo(p.x - b, p.y + b - s)
        canvas.drawPath(scratchPath, bracketPaint)
    }

    private fun drawDestination(canvas: Canvas, t: Long) {
        val end = NavSimulator.ROUTE.last()
        val blinkAlpha = if (t % 1600L < 800L) 255 else 90
        destStroke.alpha = blinkAlpha
        destCore.alpha = blinkAlpha
        canvas.save()
        canvas.rotate(45f, end.x, end.y)
        canvas.drawRect(end.x - 9f, end.y - 9f, end.x + 9f, end.y + 9f, destFill)
        canvas.drawRect(end.x - 9f, end.y - 9f, end.x + 9f, end.y + 9f, destStroke)
        canvas.drawRect(end.x - 3f, end.y - 3f, end.x + 3f, end.y + 3f, destCore)
        canvas.restore()
        poiLabelPaint.textSize = 12f
        canvas.drawText(">> " + NavSimulator.DESTINATION_NAME, end.x + 18f, end.y - 4f, poiLabelPaint)
        poiLabelPaint.textSize = 11f
    }

    private fun drawVehicle(canvas: Canvas, t: Long) {
        val pos = sim.position()
        val bearing = sim.bearingDegrees()

        val phase = (t % 2000L) / 2000f
        pulsePaint.alpha = ((1f - phase) * 230f).toInt()
        pulsePaint.strokeWidth = 2f * (1f - phase) + 0.5f
        canvas.drawCircle(pos.x, pos.y, 10f + phase * 24f, pulsePaint)
        canvas.drawCircle(pos.x, pos.y, 26f, orbitPaint)

        canvas.save()
        canvas.rotate(bearing, pos.x, pos.y)
        scratchPath.reset()
        scratchPath.moveTo(pos.x, pos.y - 14f)
        scratchPath.lineTo(pos.x + 11f, pos.y + 10f)
        scratchPath.lineTo(pos.x, pos.y + 4f)
        scratchPath.lineTo(pos.x - 11f, pos.y + 10f)
        scratchPath.close()
        canvas.drawPath(scratchPath, chevronFill)
        canvas.drawPath(scratchPath, chevronStroke)
        canvas.restore()
    }

    /** Speed chip + system microtext, anchored inside the host's visible area. */
    private fun drawHudChrome(canvas: Canvas, w: Float, h: Float) {
        val area = visibleArea ?: Rect(0, 0, w.toInt(), h.toInt())
        val density = carContext.resources.displayMetrics.density

        hudTextPaint.textSize = 10f * density
        canvas.drawText(
            "NAV_SYS v2.077 // GPS LOCK",
            area.left + 12f * density,
            area.bottom - 58f * density,
            hudTextPaint,
        )

        val panelW = 118f * density
        val panelH = 44f * density
        val px = area.left + 12f * density
        val py = area.bottom - panelH - 8f * density
        val chamfer = 8f * density
        scratchPath.reset()
        scratchPath.moveTo(px + chamfer, py)
        scratchPath.lineTo(px + panelW, py)
        scratchPath.lineTo(px + panelW, py + panelH - chamfer)
        scratchPath.lineTo(px + panelW - chamfer, py + panelH)
        scratchPath.lineTo(px, py + panelH)
        scratchPath.lineTo(px, py + chamfer)
        scratchPath.close()
        canvas.drawPath(scratchPath, speedPanelPaint)
        canvas.drawPath(scratchPath, speedPanelBorder)

        speedTextPaint.textSize = 30f * density
        canvas.drawText(
            sim.speedKmh.toString(),
            px + 12f * density,
            py + panelH - 10f * density,
            speedTextPaint,
        )
        hudTextPaint.textSize = 9f * density
        canvas.drawText(
            "KM/H",
            px + 72f * density,
            py + panelH - 12f * density,
            hudTextPaint,
        )
    }

    private fun drawScanlines(canvas: Canvas, w: Float, h: Float) {
        val paint = scanlinePaint ?: run {
            val bmp = Bitmap.createBitmap(1, 4, Bitmap.Config.ARGB_8888)
            bmp.setPixel(0, 0, Color.TRANSPARENT)
            bmp.setPixel(0, 1, Color.TRANSPARENT)
            bmp.setPixel(0, 2, Color.argb(28, 0, 0, 0))
            bmp.setPixel(0, 3, Color.argb(28, 0, 0, 0))
            Paint().apply {
                shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }.also { scanlinePaint = it }
        }
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    private fun drawVignette(canvas: Canvas, w: Float, h: Float) {
        val cached = vignettePaint
        val size = vignetteSize
        val paint = if (cached != null && size != null && size.x == w && size.y == h) {
            cached
        } else {
            Paint().apply {
                shader = RadialGradient(
                    w / 2f, h * 0.45f, max(w, h) * 0.75f,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(140, 0, 0, 0)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }.also {
                vignettePaint = it
                vignetteSize = PointF(w, h)
            }
        }
        canvas.drawRect(RectF(0f, 0f, w, h), paint)
    }
}
