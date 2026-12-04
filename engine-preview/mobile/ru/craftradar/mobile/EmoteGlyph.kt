package ru.craftradar.mobile

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.util.DisplayMetrics

/** Original 32-pixel menu artwork. Rasterize the small figure once, never during a render frame. */
internal object EmoteGlyph {
    private const val OUTLINE = 0xff111d2a.toInt()
    private const val SKIN = 0xffeab681.toInt()
    private const val SHIRT = 0xff49c6c0.toInt()
    private const val FAR_SLEEVE = 0xff3d969c.toInt()
    private const val TROUSERS = 0xff758bc4.toInt()
    private const val FAR_LEG = 0xff546896.toInt()
    private const val BOOT = 0xff3a465e.toInt()
    private const val LIGHT = 0xffd9fcf7.toInt()

    // Each limb is a joint and an endpoint relative to the shoulders. Hips start at y=7.
    private data class Limb(val jointX: Int, val jointY: Int, val endX: Int, val endY: Int)
    private data class Pose(
        val backArm: Limb = Limb(-3, 4, -3, 7), val arm: Limb = Limb(4, 4, 4, 7),
        val backLeg: Limb = Limb(-1, 10, -2, 13), val leg: Limb = Limb(2, 10, 2, 13),
        val x: Int = 15, val y: Int = 14, val tilt: Float = 0f
    )
    private val stand = Pose()
    private val running = Pose(Limb(-6, 2, -8, 0), Limb(6, 3, 8, 0),
        Limb(-3, 11, -7, 9), Limb(5, 7, 6, 11), y = 14, tilt = 12f)
    private val raisedLeft = Limb(-5, -2, -5, -7)
    private val raisedRight = Limb(6, -2, 7, -7)
    private val poses = mapOf(
        "idle" to stand,
        "walking" to Pose(Limb(-4, 4, -6, 6), Limb(6, 3, 7, 5),
            Limb(-2, 10, -5, 13), Limb(4, 10, 6, 12)),
        "running" to running,
        "hands_up_running" to running.copy(backArm = raisedLeft, arm = raisedRight),
        "hands_up_jumping" to Pose(raisedLeft, raisedRight, Limb(-4, 8, -5, 10),
            Limb(5, 8, 5, 10), y = 13),
        "flying" to Pose(Limb(-4, -4, -3, -9), Limb(5, -4, 5, -9),
            Limb(-1, 10, -1, 13), Limb(3, 10, 5, 12), x = 16, y = 16, tilt = 70f),
        "swim" to Pose(Limb(-6, 3, -6, 7), Limb(5, -4, 2, -8),
            Limb(-2, 10, -4, 12), Limb(4, 10, 3, 13), x = 16, y = 15, tilt = 88f),
        "crouch" to Pose(Limb(-4, 3, -3, 5), Limb(6, 3, 5, 5),
            Limb(-4, 8, -2, 10), Limb(5, 8, 3, 10), y = 17, tilt = 12f),
        "wave" to stand.copy(arm = Limb(7, 0, 7, -6)),
        "hit" to Pose(Limb(-5, 2, -4, 4), Limb(7, 0, 12, -1),
            Limb(-3, 10, -5, 12), Limb(4, 10, 5, 12), x = 13, tilt = 8f),
        "spin_jump" to Pose(Limb(-6, -1, -8, -3), Limb(6, 1, 8, 2),
            Limb(-3, 8, -4, 10), Limb(5, 8, 4, 10), x = 16, y = 14, tilt = -32f)
    )

    fun drawable(resources: Resources, id: String, checked: Boolean): BitmapDrawable {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        bitmap.density = DisplayMetrics.DENSITY_DEFAULT
        val canvas = Canvas(bitmap)
        val ink = Paint().apply { strokeCap = Paint.Cap.SQUARE }
        fun box(color: Int, l: Int, t: Int, r: Int, b: Int) {
            ink.color = color
            canvas.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), ink)
        }
        fun segment(color: Int, width: Float, x: Int, y: Int, xx: Int, yy: Int) {
            ink.color = color
            ink.strokeWidth = width
            canvas.drawLine(x.toFloat(), y.toFloat(), xx.toFloat(), yy.toFloat(), ink)
        }
        fun limb(x: Int, y: Int, part: Limb, cloth: Int, tip: Int) {
            with(part) {
                segment(OUTLINE, 4f, x, y, jointX, jointY)
                segment(OUTLINE, 4f, jointX, jointY, endX, endY)
                segment(cloth, 2f, x, y, jointX, jointY)
                segment(tip, 2f, jointX, jointY, endX, endY)
            }
        }
        val pose = poses[id] ?: stand
        canvas.save()
        canvas.translate(pose.x.toFloat(), pose.y.toFloat())
        canvas.rotate(pose.tilt)
        limb(-2, 1, pose.backArm, FAR_SLEEVE, SKIN)
        limb(-1, 7, pose.backLeg, FAR_LEG, BOOT)
        limb(1, 7, pose.leg, TROUSERS, BOOT)
        box(OUTLINE, -3, -1, 4, 8)
        box(SHIRT, -2, 0, 3, 7)
        box(FAR_SLEEVE, -2, 0, 0, 7)
        limb(3, 1, pose.arm, SHIRT, SKIN)
        box(OUTLINE, -4, -9, 4, 0)
        box(0xff674835.toInt(), -3, -8, 3, -5)
        box(SKIN, -3, -5, 3, -1)
        box(0xff9f7158.toInt(), -3, -5, -2, -1)
        box(OUTLINE, 0, -4, 1, -3)
        box(OUTLINE, 2, -4, 3, -3)
        canvas.restore()
        when (id) {
            "wave" -> { box(LIGHT, 24, 5, 25, 8); box(LIGHT, 26, 8, 28, 9) }
            "hands_up_jumping" -> { box(LIGHT, 10, 26, 11, 29); box(LIGHT, 18, 27, 19, 30) }
            "flying" -> { box(LIGHT, 1, 14, 6, 15); box(LIGHT, 2, 17, 5, 18) }
            "swim" -> { box(LIGHT, 2, 23, 8, 24); box(LIGHT, 8, 22, 12, 23); box(LIGHT, 12, 23, 20, 24) }
            "spin_jump" -> { box(LIGHT, 4, 8, 5, 12); box(LIGHT, 5, 7, 8, 8); box(LIGHT, 7, 6, 11, 7) }
        }
        if (checked) {
            box(OUTLINE, 22, 22, 32, 32)
            segment(LIGHT, 2f, 24, 27, 26, 29)
            segment(LIGHT, 2f, 26, 29, 30, 25)
        }
        return BitmapDrawable(resources, bitmap).apply { setFilterBitmap(false) }
    }
}
