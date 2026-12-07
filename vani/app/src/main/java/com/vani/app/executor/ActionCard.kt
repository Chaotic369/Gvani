package com.vani.app.executor

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.vani.app.VaniApp

/**
 * Centre popup shown while Vani acts: a big animated icon, a title, a short line and (for volume, brightness...) a progress bar.
 * A new action reuses the card that is already up, so a quick series of commands does not flicker.
 * Drawn above everything with the accessibility overlay (no extra permission) or "Display over other apps".
 */
class ActionCard(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var iconV: TextView? = null
    private var titleV: TextView? = null
    private var subV: TextView? = null
    private var bar: View? = null
    private var fill: View? = null
    private var card: LinearLayout? = null
    private var hide: Runnable? = null
    private var fillAnim: ValueAnimator? = null

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun accent(): Int = runCatching { Color.parseColor(VaniApp.get(ctx).latestPrefs.accent) }.getOrDefault(Color.parseColor("#E879F9"))

    fun show(spec: CardSpec) { main.post { runCatching { render(spec) } } }
    fun dismiss() { main.post { runCatching { remove(false) } } }

    private fun render(spec: CardSpec) {
        val svc = VaniAccessibilityService.instance
        if (svc == null && !Settings.canDrawOverlays(ctx)) return
        val host = svc ?: ctx
        val wm = host.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val tone = if (spec.tone == CardTone.FAIL) Color.parseColor("#F87171") else accent()
        hide?.let { main.removeCallbacks(it) }

        if (root == null) {
            val icon = TextView(host).apply { textSize = 54f; gravity = Gravity.CENTER; includeFontPadding = false }
            val title = TextView(host).apply { setTextColor(Color.WHITE); textSize = 20f; typeface = android.graphics.Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
            val sub = TextView(host).apply { setTextColor(Color.parseColor("#B3FFFFFF")); textSize = 14f; gravity = Gravity.CENTER; maxLines = 2 }
            val track = FrameLayout(host).apply { background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(Color.parseColor("#33FFFFFF")) } }
            val f = View(host)
            track.addView(f, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
            val c = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(32), dp(26), dp(32), dp(24))
                addView(icon, LinearLayout.LayoutParams(-2, -2))
                addView(title, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
                addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
                addView(track, LinearLayout.LayoutParams(dp(180), dp(6)).apply { topMargin = dp(14) })
                minimumWidth = dp(190)
            }
            val r = FrameLayout(host).apply { addView(c, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                if (svc != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.CENTER }
            wm.addView(r, lp)
            root = r; iconV = icon; titleV = title; subV = sub; bar = track; fill = f; card = c
            c.alpha = 0f; c.scaleX = 0.82f; c.scaleY = 0.82f
            c.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(1.3f)).start()
        }
        card?.background = GradientDrawable().apply {
            cornerRadius = dp(30).toFloat(); setColor(Color.parseColor("#EB0E0E14")); setStroke(dp(2), androidx.core.graphics.ColorUtils.setAlphaComponent(tone, 150))
        }
        iconV?.text = spec.icon
        titleV?.text = spec.title
        subV?.apply { text = spec.subtitle; visibility = if (spec.subtitle.isBlank()) View.GONE else View.VISIBLE }
        // a little pop on every new action, so each command is seen even when the card was already up
        iconV?.let { v -> v.scaleX = 0.6f; v.scaleY = 0.6f; v.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(2.4f)).start() }
        val b = bar; val f = fill
        if (b != null && f != null) {
            if (spec.progress == null) b.visibility = View.GONE
            else {
                b.visibility = View.VISIBLE
                f.background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(tone) }
                val full = dp(180); val to = (full * spec.progress.coerceIn(0f, 1f)).toInt()
                val from = f.layoutParams.width.coerceAtLeast(0)
                fillAnim?.cancel()
                fillAnim = ValueAnimator.ofInt(from, to).apply {
                    duration = 260
                    addUpdateListener { f.layoutParams = f.layoutParams.apply { width = it.animatedValue as Int }; f.requestLayout() }
                    start()
                }
            }
        }
        val r = Runnable { remove(true) }
        hide = r
        main.postDelayed(r, if (spec.tone == CardTone.FAIL) 2200 else 1500)
    }

    private fun remove(animate: Boolean) {
        val r = root ?: return
        val c = card
        root = null; hide?.let { main.removeCallbacks(it) }; fillAnim?.cancel()
        val wm = (VaniAccessibilityService.instance ?: ctx).getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val gone = { runCatching { wm?.removeView(r) }; Unit }
        if (animate && c != null) c.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(180).withEndAction { gone() }.start() else gone()
    }
}
