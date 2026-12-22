package com.duaco.pinguino

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import android.widget.ImageView

/** Convierte cualquier icono en un sello de 1 bit (tramado Bayer), con la tinta del tema. */
class Icons(private val ui: Ui) {
    private val mode = App.store.icons
    private val cache = LruCache<String, Bitmap>(400)
    val enabled = mode != "no"

    fun into(v: ImageView, e: Entry) {
        v.tag = e.key
        cache[e.key]?.let { v.setImageBitmap(it); return }
        v.setImageDrawable(null)
        App.repo.io.execute {
            val b = App.repo.icon(e)?.let { if (mode == "1bit") oneBit(it) else plain(it) } ?: return@execute
            App.main.post { cache.put(e.key, b); if (v.tag == e.key) v.setImageBitmap(b) }
        }
    }

    private fun plain(d: Drawable): Bitmap { val s = ui.dp(32); return render(d, s) }
    private fun render(d: Drawable, s: Int) = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, s, s); d.draw(Canvas(it)) }

    private fun oneBit(d: Drawable): Bitmap {
        val mono = if (Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable) d.monochrome else null
        val n = N; val out = IntArray(n * n)
        if (mono != null) { // silueta oficial de la app: nítida, sin tramado
            val m = n * 3 / 2; val o = (m - n) / 2 // recorta el margen de seguridad del icono adaptable
            val b = render(mono.mutate(), m)
            for (y in 0 until n) for (x in 0 until n) if (Color.alpha(b.getPixel(x + o, y + o)) > 110) out[y * n + x] = ui.t.ink
        } else {
            val b = render(d, n)
            val px = IntArray(n * n); b.getPixels(px, 0, n, 0, 0, n, n)
            val lum = FloatArray(px.size) { px[it].let { p -> (Color.red(p) * .3f + Color.green(p) * .59f + Color.blue(p) * .11f) / 255f } }
            val seen = lum.filterIndexed { i, _ -> Color.alpha(px[i]) > 128 }
            val lo = seen.minOrNull() ?: 0f; val hi = seen.maxOrNull() ?: 1f
            for (i in px.indices) {
                if (Color.alpha(px[i]) <= 128) continue
                var v = if (hi - lo > .08f) (lum[i] - lo) / (hi - lo) else .5f
                if (!ui.t.dark) v = 1 - v
                if (v > (BAYER[i / n % 4 * 4 + i % n % 4] + .5f) / 16f) out[i] = ui.t.ink
            }
        }
        // ampliado sin suavizar: píxeles honestos
        val s = Math.max(1, ui.dp(32) / n) * n
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(out, n, n, Bitmap.Config.ARGB_8888), s, s, false)
    }

    private companion object {
        const val N = 32
        val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
    }
}
