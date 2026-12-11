package io.github.atomik.keyboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import io.github.atomik.keyboard.geom.P
import io.github.atomik.keyboard.geom.TimedPoint
import io.github.atomik.keyboard.layout.Key
import io.github.atomik.keyboard.layout.KeyAction
import io.github.atomik.keyboard.layout.KeyKind
import io.github.atomik.keyboard.layout.KeyboardLayout
import io.github.atomik.keyboard.layout.Layouts
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class ShiftState { OFF, SHIFT, CAPS }

/**
 * Draws a hex-grid layout and turns touches into taps or strokes. All geometry is
 * kept in layout units; pixels are only used for drawing and raw touch input.
 */
@SuppressLint("ViewConstructor")
class HexKeyboardView(context: Context) : View(context) {

    interface Listener {
        fun onKeyTap(key: Key, secondHalf: Boolean)
        fun onKeyRepeat(key: Key)
        fun onStroke(points: List<TimedPoint>, passed: List<Key>)
    }

    var listener: Listener? = null

    var layout: KeyboardLayout = Layouts.MYKBD_ATOMIK
        set(v) {
            if (field === v) return
            field = v
            resetTouch()
            requestLayout()
            rebuildPaths()
            invalidate()
        }

    /**
     * Layout whose proportions set the view height, so switching between layers of
     * different row counts doesn't resize the keyboard. Defaults to [layout].
     */
    var measureLayout: KeyboardLayout? = null
        set(v) {
            if (field !== v) { field = v; requestLayout() }
        }

    var shiftState = ShiftState.OFF
        set(v) {
            if (field != v) { field = v; invalidate() }
        }

    var strokeEnabled = true
        set(v) {
            if (field != v) { field = v; invalidate() }
        }

    /** Fraction of the full width the keyboard may use; keys always keep their hexagonal shape. */
    var heightScale = 1f
        set(v) {
            if (field != v) { field = v; requestLayout() }
        }

    var haptics = true
    var showTrail = true

    /** Pixels per layout unit, the same on both axes so hexagons stay regular. */
    private var scale = 1f
    private var ox = 0f
    private var oy = 0f
    private val keyPaths = HashMap<Int, Path>()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(140, 0, 0, 0)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.BLACK
    }
    private val letterTypeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(170, 255, 140, 0)
    }
    private val trailPath = Path()

    private var activePointer = -1
    private var downKey: Key? = null
    private var downSecondHalf = false
    private var downPoint = P(0f, 0f)
    private var stroking = false
    private var repeating = false
    private var pressedKey: Key? = null
    private val points = ArrayList<TimedPoint>()
    private val passed = ArrayList<Key>()

    private val repeatHandler = Handler(Looper.getMainLooper())
    private val repeatRunnable = object : Runnable {
        override fun run() {
            val k = downKey ?: return
            repeating = true
            listener?.onKeyRepeat(k)
            repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }
    private val clearTrail = Runnable { trailPath.reset(); invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val m = measureLayout ?: layout
        val natural = w * m.height / m.width * heightScale
        val maxH = resources.displayMetrics.heightPixels * 0.5f
        setMeasuredDimension(w, min(natural, maxH).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rebuildPaths()
    }

    private fun rebuildPaths() {
        if (width == 0 || height == 0) return
        scale = min(width / layout.width, height / layout.height)
        ox = (width - layout.width * scale) / 2
        oy = (height - layout.height * scale) / 2
        keyPaths.clear()
        val inset = 0.95f
        for (k in layout.keys) {
            val path = Path()
            for (i in 0 until 6) {
                val a = Math.toRadians(30.0 + 60.0 * i)
                val ux = k.x + KeyboardLayout.HEX_RADIUS * inset * cos(a).toFloat()
                val uy = k.y + KeyboardLayout.HEX_RADIUS * inset * sin(a).toFloat()
                if (i == 0) path.moveTo(px(ux), py(uy)) else path.lineTo(px(ux), py(uy))
            }
            path.close()
            keyPaths[k.id] = path
        }
        outline.strokeWidth = scale * 0.02f
        trailPaint.strokeWidth = scale * 0.12f
    }

    private fun px(ux: Float) = ox + (ux - layout.minX) * scale
    private fun py(uy: Float) = oy + (uy - layout.minY) * scale
    private fun toUnits(x: Float, y: Float) = P((x - ox) / scale + layout.minX, (y - oy) / scale + layout.minY)

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(BACKGROUND)
        for (k in layout.keys) {
            val path = keyPaths[k.id] ?: continue
            fill.color = colorFor(k)
            canvas.drawPath(path, fill)
            canvas.drawPath(path, outline)
            drawLabel(canvas, k)
        }
        if (showTrail && !trailPath.isEmpty) canvas.drawPath(trailPath, trailPaint)
    }

    private fun colorFor(k: Key): Int {
        val active = when (k.action) {
            KeyAction.Shift -> shiftState == ShiftState.SHIFT
            KeyAction.CapsLock -> shiftState == ShiftState.CAPS
            KeyAction.ToggleStroke -> strokeEnabled
            else -> false
        }
        if (k == pressedKey) return PRESSED
        if (active) return ACTIVE
        return when (k.kind) {
            KeyKind.LETTER -> LETTER
            KeyKind.SPACE, KeyKind.FUNCTION -> FUNCTION
            KeyKind.DIGIT -> DIGIT
            KeyKind.PUNCT -> PUNCT
            KeyKind.NAV -> NAV
            KeyKind.SYSTEM -> SYSTEM
        }
    }

    private fun drawLabel(canvas: Canvas, k: Key) {
        val cx = px(k.x)
        val cy = py(k.y)
        if (k.isSplit) {
            val r = KeyboardLayout.HEX_RADIUS * 0.95f
            text.typeface = Typeface.DEFAULT
            text.textSize = scale * 0.3f
            canvas.drawLine(
                px(k.x + r * cos(Math.toRadians(-30.0)).toFloat()), py(k.y + r * sin(Math.toRadians(-30.0)).toFloat()),
                px(k.x + r * cos(Math.toRadians(150.0)).toFloat()), py(k.y + r * sin(Math.toRadians(150.0)).toFloat()),
                outline,
            )
            canvas.drawText(k.label, cx - scale * 0.17f, cy - scale * 0.06f, text)
            canvas.drawText(k.altLabel ?: "", cx + scale * 0.17f, cy + scale * 0.28f, text)
            return
        }
        val label = if (k.kind == KeyKind.LETTER && shiftState == ShiftState.OFF) k.label.lowercase() else k.label
        if (label.isEmpty()) return
        text.typeface = if (k.kind == KeyKind.LETTER) letterTypeface else Typeface.DEFAULT
        text.textSize = when {
            label.length > 2 -> scale * 0.26f
            k.kind == KeyKind.LETTER || k.kind == KeyKind.DIGIT -> scale * 0.5f
            else -> scale * 0.42f
        }
        canvas.drawText(label, cx, cy - (text.descent() + text.ascent()) / 2, text)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> startPointer(ev, 0)
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (stroking) return true
                if (activePointer != -1) finishPointer()
                startPointer(ev, ev.actionIndex)
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = ev.findPointerIndex(activePointer)
                if (idx < 0) return true
                for (h in 0 until ev.historySize) {
                    addPoint(ev.getHistoricalX(idx, h), ev.getHistoricalY(idx, h), ev.getHistoricalEventTime(h))
                }
                addPoint(ev.getX(idx), ev.getY(idx), ev.eventTime)
            }
            MotionEvent.ACTION_POINTER_UP -> if (ev.getPointerId(ev.actionIndex) == activePointer) finishPointer()
            MotionEvent.ACTION_UP -> if (activePointer != -1) finishPointer()
            MotionEvent.ACTION_CANCEL -> resetTouch()
        }
        return true
    }

    private fun startPointer(ev: MotionEvent, index: Int) {
        resetTouch()
        val u = toUnits(ev.getX(index), ev.getY(index))
        val key = layout.keyAt(u) ?: return
        repeatHandler.removeCallbacks(clearTrail)
        trailPath.reset()
        activePointer = ev.getPointerId(index)
        downKey = key
        downSecondHalf = layout.isSecondHalf(key, u)
        downPoint = u
        points += TimedPoint(u.x, u.y, ev.eventTime)
        if (key.letter != null) passed += key
        pressedKey = key
        trailPath.moveTo(ev.getX(index), ev.getY(index))
        if (haptics) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (key.repeatable) repeatHandler.postDelayed(repeatRunnable, REPEAT_DELAY_MS)
        invalidate()
    }

    private fun addPoint(x: Float, y: Float, t: Long) {
        val start = downKey ?: return
        val u = toUnits(x, y)
        points += TimedPoint(u.x, u.y, t)
        if (!stroking && start.letter != null && u.dist(downPoint) > STROKE_START_DIST) {
            stroking = true
            repeatHandler.removeCallbacks(repeatRunnable)
        }
        if (!stroking) return
        trailPath.lineTo(x, y)
        val k = layout.keyAt(u)
        if (k != null && k.letter != null && k != passed.lastOrNull()) passed += k
        if (k != null) pressedKey = k
        invalidate()
    }

    private fun finishPointer() {
        repeatHandler.removeCallbacks(repeatRunnable)
        val key = downKey
        if (key != null) {
            if (stroking) {
                listener?.onStroke(ArrayList(points), ArrayList(passed))
                repeatHandler.postDelayed(clearTrail, TRAIL_LINGER_MS)
            } else if (!repeating) {
                listener?.onKeyTap(key, downSecondHalf)
            }
        }
        val keepTrail = stroking
        resetTouch()
        if (!keepTrail) trailPath.reset()
        invalidate()
    }

    private fun resetTouch() {
        repeatHandler.removeCallbacks(repeatRunnable)
        activePointer = -1
        downKey = null
        stroking = false
        repeating = false
        pressedKey = null
        points.clear()
        passed.clear()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        repeatHandler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val STROKE_START_DIST = 0.45f
        private const val REPEAT_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 50L
        private const val TRAIL_LINGER_MS = 180L

        // Colors from the myKbd ATOMIK skin.
        private val BACKGROUND = Color.rgb(24, 24, 32)
        private val LETTER = Color.rgb(51, 204, 255)
        private val FUNCTION = Color.rgb(51, 102, 255)
        private val DIGIT = Color.rgb(153, 153, 204)
        private val PUNCT = Color.rgb(204, 204, 204)
        private val NAV = Color.rgb(170, 170, 210)
        private val SYSTEM = Color.rgb(128, 0, 192)
        private val PRESSED = Color.rgb(255, 230, 120)
        private val ACTIVE = Color.rgb(255, 170, 60)
    }
}
