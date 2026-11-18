/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.text.Collator
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class LaunchableApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap? = null,
)

private val appIconCache = object : LruCache<String, ImageBitmap>(192) {}

internal fun cachedAppIcon(packageName: String): ImageBitmap? = appIconCache.get(packageName)

internal fun loadAppIcon(context: Context, packageName: String, iconSizePx: Int): ImageBitmap? {
    appIconCache.get(packageName)?.let { return it }
    return runCatching {
        context.packageManager.getApplicationIcon(packageName)
            .toBitmap(iconSizePx, iconSizePx)
            .asImageBitmap()
            .also { appIconCache.put(packageName, it) }
    }.getOrNull()
}

@Composable
internal fun rememberAppIcon(packageName: String): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val density = LocalDensity.current.density
    val iconSizePx = remember(density) { (44 * density).roundToInt().coerceAtLeast(1) }
    var icon by remember(packageName) { mutableStateOf(cachedAppIcon(packageName)) }

    LaunchedEffect(packageName, iconSizePx) {
        if (icon == null) {
            icon = withContext(Dispatchers.IO) {
                loadAppIcon(context, packageName, iconSizePx)
            }
        }
    }
    return icon
}

@Composable
internal fun AppLauncherIcon(
    packageName: String,
    size: Dp = 44.dp,
    cornerRadius: Dp = 13.dp,
) {
    val icon = rememberAppIcon(packageName)
    val shape = RoundedCornerShape(cornerRadius)
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier.size(size).clip(shape),
        )
    } else {
        Surface(
            modifier = Modifier.size(size),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Apps,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

internal fun installedApps(context: Context, includeIcons: Boolean = false): List<LaunchableApp> {
    val pm = context.packageManager
    val collator = Collator.getInstance()
    val iconSize = if (includeIcons) {
        (44 * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    } else 0
    return pm.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
        PackageManager.ResolveInfoFlags.of(0),
    ).distinctBy { it.activityInfo.packageName }
        .map { info ->
            val pkg = info.activityInfo.packageName
            val icon = if (includeIcons) {
                appIconCache.get(pkg) ?: info.loadIcon(pm).toBitmap(iconSize, iconSize).asImageBitmap().also {
                    appIconCache.put(pkg, it)
                }
            } else {
                cachedAppIcon(pkg)
            }
            LaunchableApp(pkg, info.loadLabel(pm).toString(), icon)
        }
        .sortedWith { first, second -> collator.compare(first.label, second.label) }
}
