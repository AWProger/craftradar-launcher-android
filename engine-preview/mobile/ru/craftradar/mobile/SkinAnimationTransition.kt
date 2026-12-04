package ru.craftradar.mobile

import com.mio.skin.PlayerAnimation
import com.mio.skin.PlayerModel
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Blends model poses and camera pullback on the skin renderer's thread. */
internal class SkinAnimationTransition(private val model: PlayerModel) {
    private val parts = model.skinParts + model.cape
    private val root = parts.size * PART_VALUES
    private val source = FloatArray(root + ROOT_VALUES)
    private val previousTarget = FloatArray(source.size)
    private var current: PlayerAnimation? = null
    private var blending = false
    private var elapsed = 0f
    private var sourcePullback = 0f

    var cameraPullback = 0f
        private set

    fun update(animation: PlayerAnimation, deltaSeconds: Float) {
        if (current !== animation) {
            blending = current != null
            if (blending) saveDisplayedPose()
            elapsed = 0f
            current = animation
            if (!blending) model.resetJoints()
        }

        // Build each target pose independently of the blend applied to the last frame.
        if (blending) model.resetJoints()
        animation.update(model, deltaSeconds)
        if (!blending || elapsed >= DURATION) {
            blending = false
            cameraPullback = animation.cameraPullback
            return
        }

        val progress = elapsed / DURATION
        val weight = progress * progress * (3f - 2f * progress)
        mixPose(weight)
        cameraPullback = sourcePullback + (animation.cameraPullback - sourcePullback) * weight
        elapsed += deltaSeconds
    }

    private fun saveDisplayedPose() {
        for (index in parts.indices) {
            val part = parts[index]
            val offset = index * PART_VALUES
            source[offset] = part.posX
            source[offset + 1] = part.posY
            source[offset + 2] = part.posZ
            source[offset + 3] = part.rotationX
            source[offset + 4] = part.rotationY
            source[offset + 5] = part.rotationZ
        }
        source[root] = model.rootX
        source[root + 1] = model.rootY
        source[root + 2] = model.rootZ
        source[root + 3] = model.rootRotationX
        source[root + 4] = model.rootRotationY
        source[root + 5] = model.rootRotationZ
        source[root + 6] = model.rootScaleY
        source[root + 7] = model.rootScaleXZ
        sourcePullback = cameraPullback
    }

    private fun mixPose(weight: Float) {
        for (index in parts.indices) {
            val part = parts[index]
            val offset = index * PART_VALUES
            part.posX = mix(part.posX, offset, weight)
            part.posY = mix(part.posY, offset + 1, weight)
            part.posZ = mix(part.posZ, offset + 2, weight)
            part.rotationX = mixAngle(part.rotationX, offset + 3, weight)
            part.rotationY = mixAngle(part.rotationY, offset + 4, weight)
            part.rotationZ = mixAngle(part.rotationZ, offset + 5, weight)
        }
        model.rootX = mix(model.rootX, root, weight)
        model.rootY = mix(model.rootY, root + 1, weight)
        model.rootZ = mix(model.rootZ, root + 2, weight)
        model.rootRotationX = mixAngle(model.rootRotationX, root + 3, weight)
        model.rootRotationY = mixAngle(model.rootRotationY, root + 4, weight)
        model.rootRotationZ = mixAngle(model.rootRotationZ, root + 5, weight)
        model.rootScaleY = mix(model.rootScaleY, root + 6, weight)
        model.rootScaleXZ = mix(model.rootScaleXZ, root + 7, weight)
    }

    private fun mix(target: Float, index: Int, weight: Float): Float =
        source[index] + (target - source[index]) * weight

    private fun mixAngle(target: Float, index: Int, weight: Float): Float {
        val last = if (elapsed == 0f) source[index] else previousTarget[index]
        val difference = target - last
        val continuousTarget = last + atan2(sin(difference), cos(difference))
        previousTarget[index] = continuousTarget
        return mix(continuousTarget, index, weight)
    }

    private companion object {
        const val PART_VALUES = 6
        const val ROOT_VALUES = 8
        const val DURATION = .32f
    }
}
