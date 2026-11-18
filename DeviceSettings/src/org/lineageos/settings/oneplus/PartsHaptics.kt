/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.oneplus

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

internal enum class PartsHaptic {
    TEXTURE_TICK,
    TICK,
    CLICK,
    TOGGLE_ON,
    TOGGLE_OFF,
    CONFIRM,
}

internal class PartsHaptics(private val view: View) {
    fun perform(haptic: PartsHaptic) {
        val constant = when (haptic) {
            PartsHaptic.TEXTURE_TICK -> HapticFeedbackConstants.CLOCK_TICK
            PartsHaptic.TICK -> HapticFeedbackConstants.SEGMENT_TICK
            PartsHaptic.CLICK -> HapticFeedbackConstants.CONTEXT_CLICK
            PartsHaptic.TOGGLE_ON, PartsHaptic.TOGGLE_OFF -> HapticFeedbackConstants.TOGGLE_ON
            PartsHaptic.CONFIRM -> HapticFeedbackConstants.CONFIRM
        }
        view.performHapticFeedback(constant)
    }

    fun toggle(checked: Boolean) {
        perform(PartsHaptic.TOGGLE_ON)
    }
}

@Composable
internal fun rememberPartsHaptics(): PartsHaptics {
    val view = LocalView.current
    return remember(view) { PartsHaptics(view) }
}
