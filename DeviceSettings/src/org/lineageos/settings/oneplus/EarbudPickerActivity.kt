// SPDX-FileCopyrightText: 2026 The LineageOS Project
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.settings.oneplus

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.lineageos.settings.oneplus.ui.theme.ExpressiveTheme

class EarbudPickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DeviceExtras.isSystemUser()) {
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            ExpressiveTheme {
                val snapshot = rememberMelodySnapshot(active = true)
                LaunchedEffect(snapshot) {
                    if (snapshot != null &&
                        (!snapshot.melodyAvailable || !snapshot.bluetoothEnabled || snapshot.earbuds.isEmpty())
                    ) {
                        Toast.makeText(
                            this@EarbudPickerActivity,
                            R.string.parts_earbud_unavailable,
                            Toast.LENGTH_SHORT,
                        ).show()
                        finish()
                    }
                }
                val earbuds = snapshot?.earbuds.orEmpty()
                if (earbuds.isNotEmpty()) {
                    EarbudPickerDialog(
                        earbuds = earbuds,
                        onSelect = { earbud ->
                            launchMelodyEarbud(this@EarbudPickerActivity, earbud)
                            finish()
                        },
                        onDismiss = { finish() },
                    )
                }
            }
        }
    }
}

@Composable
private fun EarbudPickerDialog(
    earbuds: List<MelodyEarbud>,
    onSelect: (MelodyEarbud) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberPartsHaptics()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Surface(
                modifier = Modifier.size(60.dp),
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        },
        title = {
            Text(
                text = stringResource(R.string.earbud_picker_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.earbud_picker_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    earbuds.forEachIndexed { index, earbud ->
                        PartsNavRow(
                            title = earbud.label,
                            summary = stringResource(
                                if (earbud.connected) {
                                    R.string.earbud_connected_badge
                                } else {
                                    R.string.earbud_tile_disconnected
                                },
                            ),
                            index = index,
                            count = earbuds.size,
                            icon = Icons.Rounded.Headphones,
                            containerColor = if (earbud.connected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            onClick = { onSelect(earbud) },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = {
                    haptics.perform(PartsHaptic.CLICK)
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Text(
                    text = stringResource(android.R.string.cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.extraLarge,
    )
}
