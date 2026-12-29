package com.duaco.pinguino

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs

/** Dos páginas (inicio y panel) y los gestos sobre el vacío. */
@SuppressLint("ViewConstructor")
class Pager(ui: Ui, private val cb: Callback) : FrameLayout(ui.ctx) {
    interface Callback { fun up(); fun down(); fun hold(); fun doubleTap(); fun page(i: Int)
        /** Se está jalando: dy con signo, tension de 0 a 1 (truena), x del dedo, y0 donde se agarró. */
        fun pull(dy: Float, tension: Float, x: Float, y0: Float)
        /** Dos dedos, o uno hacia la derecha donde ya no hay página. */
        fun two(up: Boolean); fun right()
        /** Se soltó antes de llegar al punto. */
        fun let()
    }

    var page = 0; private set
    private var pos = 0f
    private var x0 = 0f; private var y0 = 0f; private var from = 0f; private var mode = 0 // 0 quieto, 1 horizontal, 2 vertical, 3 vertical ya atendido, 4 dos dedos, 5 ya atendidos
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val reach = ui.dp(Hand.pull); private val reachDown = ui.dp(DOWN) // hasta aquí hay que jalar
    private var vt: VelocityTracker? = null
    private var anim: ValueAnimator? = null
    private val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onLongPress(e: MotionEvent) { if (mode == 0 && page == 0) cb.hold() }
        override fun onDoubleTap(e: MotionEvent): Boolean { if (page == 0) cb.doubleTap(); return true }
    })

    private fun place(p: Float) {
        pos = p
        for (i in 0 until childCount) getChildAt(i).run { translationX = (i - p) * this@Pager.width; visibility = if (abs(i - p) < 1f) VISIBLE else INVISIBLE }
    }
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(c, l, t, r, b); if (anim?.isRunning != true && mode != 1) place(page.toFloat()) }

    fun go(i: Int, animate: Boolean = true) {
        page = i.coerceIn(0, childCount - 1); anim?.cancel(); cb.page(page)
        if (!animate || width == 0) return place(page.toFloat())
        anim = ValueAnimator.ofFloat(pos, page.toFloat()).setDuration(230).apply {
            interpolator = DecelerateInterpolator(1.8f); addUpdateListener { place(it.animatedValue as Float) }; start()
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { val moving = anim?.isRunning == true; begin(e); if (moving) mode = 1 } // atrapa la página en el aire
            MotionEvent.ACTION_POINTER_DOWN -> two(e)
            MotionEvent.ACTION_MOVE -> { vt?.addMovement(e); decide(e) }
        }
        return mode != 0
    }
    private fun begin(e: MotionEvent) { x0 = e.x; y0 = e.y; from = pos; mode = 0; anim?.cancel(); vt?.recycle(); vt = VelocityTracker.obtain().also { it.addMovement(e) } }
    private fun decide(e: MotionEvent) {
        if (mode != 0) return
        val dx = abs(e.x - x0); val dy = abs(e.y - y0)
        if (dx > slop && dx > dy * 1.2f) {
            mode = 1; from = pos; x0 += if (e.x > x0) slop else -slop // conserva lo ya recorrido
        } else if (page == 0 && dy > slop * 1.2f && dy > dx) mode = 2
    }

    private var ym = 0f
    private fun mid(e: MotionEvent) = (e.getY(0) + e.getY(1)) / 2
    private fun two(e: MotionEvent) { if (page != 0 || mode == 1 || mode == 3 || mode == 5) return; if (mode == 2) cb.let(); mode = 4; ym = mid(e); MotionEvent.obtain(e).run { action = MotionEvent.ACTION_CANCEL; taps.onTouchEvent(this); recycle() } }

    private fun drag(e: MotionEvent) {
        val dy = e.y - y0
        // si agarraste muy arriba no cabe el jalón completo: se acorta
        val p = if (dy < 0) -dy / minOf(reach, maxOf(reach * .4f, y0 * .8f)) else dy / reachDown
        if (p >= 1f) vertical(e) else cb.pull(dy, p, e.x, y0)
    }
    private fun vertical(e: MotionEvent) { mode = 3; if (e.y < y0) cb.up() else cb.down() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (mode < 4) taps.onTouchEvent(e)
        if (e.actionMasked != MotionEvent.ACTION_DOWN) vt?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (mode == 0) begin(e)
            MotionEvent.ACTION_POINTER_DOWN -> two(e)
            MotionEvent.ACTION_MOVE -> { decide(e); if (mode == 4 && e.pointerCount > 1) { val d = mid(e) - ym; if (abs(d) > reachDown * .8f) { mode = 5; cb.two(d < 0) } }; if (mode == 2) drag(e); if (mode == 1) place((from - (e.x - x0) / width).coerceIn(-.04f, childCount - .96f)) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                vt?.computeCurrentVelocity(1000); val v = vt?.xVelocity ?: 0f; vt?.recycle(); vt = null
                val fling = 500 * resources.displayMetrics.density
                // un jalón rápido puede traer su último tramo junto con el "soltar"
                if (mode == 2 && e.actionMasked == MotionEvent.ACTION_UP) drag(e)
                if (mode == 2) cb.let()
                if (mode == 1 && e.actionMasked == MotionEvent.ACTION_UP) pos = (from - (e.x - x0) / width).coerceIn(0f, childCount - 1f)
                if (mode == 1 && page == 0 && from == 0f && e.actionMasked == MotionEvent.ACTION_UP && e.x - x0 > reachDown * .7f) cb.right()
                if (mode == 1) go(if (v < -fling) page + 1 else if (v > fling) page - 1 else Math.round(pos))
                else if (pos != page.toFloat()) go(page)
                mode = 0
            }
        }
        return true
    }

    companion object { const val UP = 208f; const val DOWN = 72f }
}
