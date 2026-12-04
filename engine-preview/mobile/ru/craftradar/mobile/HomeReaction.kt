package ru.craftradar.mobile

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.roundToInt

/** Decorative reaction anchored to the model. The overlay never moves or intercepts controls. */
internal class HomeReaction(private val host: ViewGroup, private val chip: TextView) {
    fun dismiss(animate: Boolean) {
        chip.animate().cancel()
        if (animate && host.isAttachedToWindow && LauncherAppearance.motionEnabled(host.context)) {
            chip.animate().alpha(0f).setDuration(120).withEndAction { host.overlay.remove(chip) }.start()
        } else host.overlay.remove(chip)
    }

    companion object {
        fun show(viewer: View, emotion: String): HomeReaction? {
            val host = viewer.parent as? ViewGroup ?: return null
            if (!viewer.isShown || !LauncherAppearance.homeGesturesEnabled(host.context)) return null
            val symbol = when (emotion) {
                "wave" -> "👋"
                "crouch" -> "👀"
                "hands_up_jumping" -> "✦"
                "spin_jump" -> "✨"
                "hit" -> "⚡"
                else -> return null
            }
            val density = viewer.resources.displayMetrics.density
            val size = (36 * density).roundToInt()
            if (viewer.width < 2 * size || viewer.height < 2 * size) return null
            val left = viewer.left + (viewer.width * .72f).toInt().coerceAtMost(viewer.width - size)
            val top = viewer.top + (viewer.height * .18f).toInt()
            val colors = LauncherAppearance.palette(viewer.context)
            val chip = TextView(viewer.context).apply {
                text = symbol
                textSize = 19f
                gravity = Gravity.CENTER
                setTextColor(colors.text())
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                background = GradientDrawable().apply {
                    setColor(colors.panel())
                    setStroke(density.roundToInt().coerceAtLeast(1), colors.border())
                    cornerRadius = 9 * density
                }
                alpha = 0f
                translationY = 4 * density
            }
            val exact = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
            chip.measure(exact, exact)
            chip.layout(left, top, left + size, top + size)
            host.overlay.add(chip)
            chip.animate().alpha(1f).translationY(0f).setDuration(160).start()
            return HomeReaction(host, chip)
        }
    }
}
