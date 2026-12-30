/*
 * Desktop JVM implementation of [liquidDropsMask] using path union fallback.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp

@Composable
actual fun Modifier.liquidDropsMask(
    drops: () -> GlassDrops,
    rimColor: Color,
    enabled: Boolean,
    premium: Boolean,
): Modifier {
    if (!enabled) return this
    val panelPath = remember { Path() }
    val buttonPath = remember { Path() }
    val mergedPath = remember { Path() }
    return drawWithContent {
        val d = drops()
        if (d.isEmpty) return@drawWithContent
        panelPath.reset()
        buttonPath.reset()
        mergedPath.reset()
        val hasPanel = d.panel.width > 1f && d.panel.height > 1f
        if (hasPanel) panelPath.addRoundRect(d.panelRound)
        if (d.hasButton) buttonPath.addRoundRect(d.buttonRound)
        val clip = when {
            hasPanel && d.hasButton -> mergedPath.apply { op(panelPath, buttonPath, PathOperation.Union) }
            hasPanel -> panelPath
            else -> buttonPath
        }
        clipPath(clip) {
            this@drawWithContent.drawContent()
        }
        if (rimColor.alpha > 0.005f) {
            drawPath(
                path = clip,
                color = rimColor,
                style = Stroke(width = 0.75.dp.toPx()),
            )
        }
    }
}
