/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private const val CYCLE_SECONDS = 30

private class SpeakerPlayback(private val context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change -> if (change < 0) stop() }
        .build()
    private var player: MediaPlayer? = null
    private var focusHeld = false

    var active by mutableStateOf(false)
        private set
    var remaining by mutableIntStateOf(CYCLE_SECONDS)
        private set

    private val tick = object : Runnable {
        override fun run() {
            if (--remaining <= 0) stop() else handler.postDelayed(this, 1000)
        }
    }

    fun start() {
        val audio = manager ?: return fail()
        val speaker = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } ?: return fail()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            // AudioManager registers the listener before it learns whether focus was granted.
            audio.abandonAudioFocusRequest(focus)
            fail()
            return
        }
        focusHeld = true
        try {
            val current = MediaPlayer.create(
                context, R.raw.clear_speaker_sound, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE,
            ) ?: return fail()
            player = current
            if (!current.setPreferredDevice(speaker)) return fail()
            current.setVolume(0f, 0f)
            current.isLooping = true
            current.setOnErrorListener { _, _, _ -> fail(); true }
            current.addOnRoutingChangedListener({ checkRoute(current, timedOut = false) }, handler)
            current.start()
            active = true
            checkRoute(current, timedOut = false)
            handler.postDelayed({ checkRoute(current, timedOut = true) }, 1000)
        } catch (e: RuntimeException) {
            Log.w("OnePlusParts", "Cannot play speaker cleaning tone", e)
            fail()
        }
    }

    private fun checkRoute(current: MediaPlayer, timedOut: Boolean) {
        if (player !== current) return
        val route = current.routedDevice
        if (route?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
            current.setVolume(1f, 1f)
            if (!handler.hasCallbacks(tick)) handler.postDelayed(tick, 1000)
        } else {
            current.setVolume(0f, 0f)
            if (route != null || timedOut) fail()
        }
    }

    private fun fail() {
        stop()
        Toast.makeText(context, R.string.speaker_unavailable, Toast.LENGTH_SHORT).show()
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        if (focusHeld) manager?.abandonAudioFocusRequest(focus)
        focusHeld = false
        active = false
        remaining = CYCLE_SECONDS
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ClearSpeakerSection(active: Boolean) {
    val context = LocalContext.current
    val haptics = rememberPartsHaptics()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playback = remember { SpeakerPlayback(context) }
    val motion = MaterialTheme.motionScheme
    DisposableEffect(lifecycle, playback) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) playback.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            playback.stop()
        }
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(active, expanded) {
        if (!active || !expanded) playback.stop()
    }
    val progress by animateFloatAsState(
        targetValue = if (playback.active) 1f - playback.remaining.toFloat() / CYCLE_SECONDS else 0f,
        animationSpec = motion.defaultEffectsSpec(),
        label = "speaker_cycle_progress",
    )
    val cardColor by animateColorAsState(
        targetValue = if (playback.active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "speaker_card_color",
    )
    val fabCorner by animateDpAsState(
        targetValue = if (playback.active) 22.dp else 32.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "speaker_fab_corner",
    )
    val fabInteraction = remember { MutableInteractionSource() }
    val playbackAction = stringResource(if (playback.active) R.string.speaker_stop else R.string.speaker_start)

    PartsSectionCard(
        title = stringResource(R.string.clear_speaker_title),
        subtitle = stringResource(R.string.parts_clear_speaker_subtitle),
        icon = Icons.AutoMirrored.Rounded.VolumeUp,
        expanded = expanded,
        onToggleExpand = { expanded = !expanded },
        trailing = if (playback.active) {
            {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(
                        text = stringResource(R.string.speaker_remaining, playback.remaining),
                        style = MaterialTheme.typography.labelMediumEmphasized.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        } else null,
    ) {
        PartsReveal(expanded) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = cardColor,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        Modifier.widthIn(max = 228.dp).fillMaxWidth().aspectRatio(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularWavyProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxSize().padding(10.dp),
                            amplitude = { if (playback.active) 1f else 0.1f },
                        )
                        LargeFloatingActionButton(
                            onClick = {
                                haptics.toggle(!playback.active)
                                if (playback.active) playback.stop() else playback.start()
                            },
                            interactionSource = fabInteraction,
                            shape = RoundedCornerShape(fabCorner),
                            modifier = Modifier
                                .size(92.dp)
                                .expressivePress(fabInteraction, scaleDown = 0.94f)
                                .semantics { contentDescription = playbackAction },
                        ) {
                            AnimatedPlayPauseIcon(
                                isPlaying = playback.active,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                    AnimatedContent(
                        targetState = if (playback.active) {
                            stringResource(R.string.speaker_remaining, playback.remaining)
                        } else {
                            playbackAction
                        },
                        transitionSpec = {
                            (slideInVertically(motion.fastSpatialSpec()) { it / 2 } +
                                fadeIn(motion.fastEffectsSpec())) togetherWith
                                (slideOutVertically(motion.fastSpatialSpec()) { -it / 2 } +
                                    fadeOut(motion.fastEffectsSpec()))
                        },
                        label = "speaker_status_label",
                    ) { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleLargeEmphasized.copy(
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                    Text(
                        text = stringResource(R.string.speaker_cycle_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
