/*
 * SPDX-FileCopyrightText: 2025 Paranoid Android
 *                         2026 zylhdrXP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.oneplus

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnimatedPlayPauseIcon(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val fraction by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "play_pause_fraction",
    )
    val rotation by animateFloatAsState(
        targetValue = if (isPlaying) 90f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "play_pause_rotation",
    )
    val leftPath = remember { Path() }
    val rightPath = remember { Path() }
    val mergedPath = remember { Path() }
    val paint = remember { Paint().apply { isAntiAlias = true } }
    var lastCornerWidth = remember { -1f }

    Canvas(modifier = modifier.graphicsLayer { rotationZ = rotation }) {
        val w = size.width
        val h = size.height

        fun lerp(start: Float, stop: Float, f: Float): Float = start + (stop - start) * f

        val l1x = lerp(0.35f, 0.2f, fraction) * w
        val l1y = lerp(0.2f, 0.6f, fraction) * h
        val l2x = lerp(0.56f, 0.8f, fraction) * w
        val l2y = lerp(0.32f, 0.6f, fraction) * h
        val l3x = lerp(0.56f, 0.8f, fraction) * w
        val l3y = lerp(0.68f, 0.75f, fraction) * h
        val l4x = lerp(0.35f, 0.2f, fraction) * w
        val l4y = lerp(0.8f, 0.75f, fraction) * h

        leftPath.reset()
        leftPath.moveTo(l1x, l1y)
        leftPath.lineTo(l2x, l2y)
        leftPath.lineTo(l3x, l3y)
        leftPath.lineTo(l4x, l4y)
        leftPath.close()

        val r1x = lerp(0.54f, 0.2f, fraction) * w
        val r1y = lerp(0.32f, 0.25f, fraction) * h
        val r2x = lerp(0.85f, 0.8f, fraction) * w
        val r2y = lerp(0.5f, 0.25f, fraction) * h
        val r3x = lerp(0.85f, 0.8f, fraction) * w
        val r3y = lerp(0.5f, 0.4f, fraction) * h
        val r4x = lerp(0.54f, 0.2f, fraction) * w
        val r4y = lerp(0.68f, 0.4f, fraction) * h

        rightPath.reset()
        rightPath.moveTo(r1x, r1y)
        rightPath.lineTo(r2x, r2y)
        rightPath.lineTo(r3x, r3y)
        rightPath.lineTo(r4x, r4y)
        rightPath.close()

        mergedPath.reset()
        mergedPath.op(leftPath, rightPath, PathOperation.Union)

        paint.color = color
        if (lastCornerWidth != w) {
            lastCornerWidth = w
            paint.pathEffect = PathEffect.cornerPathEffect(w * 0.1f)
        }

        drawIntoCanvas { canvas ->
            canvas.drawPath(mergedPath, paint)
        }
    }
}
