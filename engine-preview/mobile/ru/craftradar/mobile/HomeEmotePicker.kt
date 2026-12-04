package ru.craftradar.mobile

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Space
import android.widget.Switch
import com.mio.skin.OnAnimationSelectedListener
import com.mio.skin.OnOverlayToggledListener
import com.mio.skin.PlayerAnimation
import com.mio.skin.SkinAnimations
import com.mio.skin.SkinTapSound
import com.tungsten.fcl.R
import kotlin.math.roundToInt

/** Uses the same registered animations and immediate settings as the native game renderer. */
class HomeEmotePicker(
    private val context: Context,
    private val current: PlayerAnimation?,
    private val overlayEnabled: Boolean,
    private val onSelected: OnAnimationSelectedListener,
    private val onOverlayToggled: OnOverlayToggledListener
) {
    private val accent = LauncherAppearance.accent(context)
    private val muted = Color.rgb(163, 183, 199)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun show() {
        val config = context.resources.configuration
        val width = (config.screenWidthDp - 12).coerceIn(1, 736)
        val columns = ((width - 32) / (152f * config.fontScale)).toInt().coerceIn(1, 3)
        val builder = CrDialogs.builder(context).setTitle(R.string.cr_home_emotions)
        val ui = builder.context
        val scroll = ScrollView(ui)
        val body = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(2), dp(13), dp(3))
        }
        scroll.addView(body)
        val dialog = builder.setView(scroll).setNegativeButton(R.string.close, null).create()
        var active: RadioButton? = null
        SkinAnimations.entries.chunked(columns).forEach { entries ->
            val row = LinearLayout(ui).apply { isBaselineAligned = false }
            body.addView(row)
            for (entry in entries) {
                val checked = current?.javaClass == entry.type
                val choice = RadioButton(ui).apply {
                    setText(entry.nameRes)
                    textSize = 14f
                    isChecked = checked
                    minWidth = 0
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    buttonTintList = null
                    buttonDrawable = EmoteGlyph.drawable(resources, entry.id, checked)
                    ButtonArt.apply(this, checked)
                    setPaddingRelative(dp(6), dp(4), dp(6), dp(4))
                    // CompoundButton sets the text minimum to its indicator height when installing it.
                    minHeight = dp(48)
                    minimumHeight = dp(48)
                    setOnClickListener {
                        onSelected.onSelected(entry.factory())
                        dialog.dismiss()
                    }
                }
                if (checked) active = choice
                row.addView(choice, cell())
            }
            repeat(columns - entries.size) { row.addView(Space(ui), cell()) }
        }
        val switches = LinearLayout(ui).apply {
            orientation = if (columns > 1) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            isBaselineAligned = false
        }
        body.addView(switches)
        fun setting(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
            val toggle = Switch(ui).apply {
                setText(label)
                textSize = 14f
                setTextColor(ButtonArt.foregroundColors(context, false))
                switchPadding = dp(6)
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(10), dp(4), dp(10), dp(4))
                isChecked = checked
                thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(accent, muted))
                background = ButtonArt.background(context, false)
                minHeight = dp(48)
                minimumHeight = dp(48)
                setOnCheckedChangeListener { _, value -> change(value) }
            }
            val size = if (columns > 1) cell() else
                LinearLayout.LayoutParams(-1, WRAP_CONTENT).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            switches.addView(toggle, size)
        }
        setting(R.string.skin_solid_layer, overlayEnabled, onOverlayToggled::onToggled)
        setting(R.string.skin_tap_sound, SkinTapSound.isEnabled, SkinTapSound::setEnabled)
        dialog.window?.setWindowAnimations(0)
        dialog.show()
        dialog.window?.setLayout(dp(width), WRAP_CONTENT)
        active?.let { choice -> choice.post {
            choice.requestRectangleOnScreen(Rect(0, 0, choice.width, choice.height), true)
        } }
        if (LauncherAppearance.motionEnabled(context)) {
            body.alpha = .75f
            body.translationY = dp(5).toFloat()
            body.animate().alpha(1f).translationY(0f).setDuration(150L).start()
        }
    }

    private fun cell() = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
        setMargins(dp(2), dp(2), dp(2), dp(2))
    }

}
