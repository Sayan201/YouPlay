/*
 * Android implementation of [liquidDropsMask].
 *
 * AGSL shader adapted from Yahel0506/Auden (GPL-3.0) & IPR (https://github.com/ktiays/IPR, MIT).
 * Copyright (c) 2026 ktiays.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp

private const val LIQUID_DROPS_AGSL = """
uniform float4 uPanel;
uniform float  uPanelR;
uniform float4 uButton;
uniform float  uButtonR;
uniform float  uBlend;
uniform float  uDrawMode;
uniform float  uPremium;
uniform float4 uRimColor;

float sdRoundBox(float2 p, float2 b, float r) {
    float rr = min(r, min(b.x, b.y));
    float2 q = abs(p) - b + float2(rr);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rr;
}

float smin(float a, float b, float k) {
    if (k <= 0.001) return min(a, b);
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}

float dropsSdf(float2 p) {
    float d1 = sdRoundBox(p - uPanel.xy, uPanel.zw, uPanelR);
    float d2 = sdRoundBox(p - uButton.xy, uButton.zw, uButtonR);
    return smin(d1, d2, uBlend);
}

half4 main(float2 coord) {
    float d = dropsSdf(coord);
    if (uDrawMode < 0.5) {
        float cov = clamp(0.5 - d, 0.0, 1.0);
        return half4(half(cov), half(cov), half(cov), half(cov));
    }
    if (d > 2.6 || (uPremium < 0.5 && d < -2.6)) return half4(0.0);
    if (uPremium >= 0.5 && d < -18.0) return half4(0.0);
    float insideMask = clamp(0.5 - d, 0.0, 1.0);
    float eps = 1.0;
    float gx = dropsSdf(coord + float2(eps, 0.0)) - dropsSdf(coord - float2(eps, 0.0));
    float gy = dropsSdf(coord + float2(0.0, eps)) - dropsSdf(coord - float2(0.0, eps));
    float2 g = float2(gx, gy);
    float gl = length(g);
    float2 n = gl > 0.0001 ? g / gl : float2(0.0, -1.0);
    float2 lightDir = normalize(float2(-0.55, -0.83));
    float dirLight = clamp(dot(n, lightDir) * 0.5 + 0.5, 0.25, 1.0);
    if (uPremium < 0.5) {
        float edge = 1.0 - smoothstep(0.0, 1.65, abs(d + 0.5));
        if (edge <= 0.001) return half4(0.0);
        float a = edge * insideMask * dirLight * uRimColor.a;
        return half4(half3(uRimColor.rgb * a), half(a));
    }
    // Premium Liquid Glass rim: crisp Fresnel specular edge with subtle chromatic split
    // plus a soft inner curved highlight band matching settled AGSL lens panels.
    float rEdge = 1.0 - smoothstep(0.0, 2.0, abs(d + 0.55 - 0.85));
    float gEdge = 1.0 - smoothstep(0.0, 2.0, abs(d + 0.55));
    float bEdge = 1.0 - smoothstep(0.0, 2.0, abs(d + 0.55 + 0.85));
    float rimPeak = max(rEdge, max(gEdge, bEdge));
    float rimStrength = min(uRimColor.a * 1.45, 0.90) * dirLight * insideMask;
    float rimA = rimPeak * rimStrength;
    float innerDepth = smoothstep(-16.0, 0.0, d) * insideMask;
    float topSheen = pow(clamp(dot(n, lightDir) * 0.5 + 0.5, 0.0, 1.0), 2.2);
    float sheenA = innerDepth * topSheen * 0.20;
    float totalA = clamp(rimA + sheenA, 0.0, 1.0);
    if (totalA <= 0.001) return half4(0.0);
    float3 rimCol = float3(
        mix(uRimColor.r, 1.0, 0.65) * rEdge,
        mix(uRimColor.g, 1.0, 0.60) * gEdge,
        mix(uRimColor.b, 1.0, 0.72) * bEdge
    ) * rimStrength;
    float3 premul = clamp(rimCol + float3(sheenA), 0.0, totalA);
    return half4(half3(premul), half(totalA));
}
"""

private const val OFF_SCREEN = -100_000f

@Composable
actual fun Modifier.liquidDropsMask(
    drops: () -> GlassDrops,
    rimColor: Color,
    enabled: Boolean,
    premium: Boolean,
): Modifier {
    if (!enabled) return this
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        liquidDropsMaskApi33(drops, rimColor, premium)
    } else {
        liquidDropsMaskFallback(drops, rimColor)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.liquidDropsMaskApi33(
    drops: () -> GlassDrops,
    rimColor: Color,
    premium: Boolean,
): Modifier {
    // Two separate shader instances so mask and rim commands never race on shared uniforms.
    val maskPair = remember {
        val shader = RuntimeShader(LIQUID_DROPS_AGSL)
        shader to ShaderBrush(shader)
    }
    val rimPair = remember {
        val shader = RuntimeShader(LIQUID_DROPS_AGSL)
        shader to ShaderBrush(shader)
    }
    val layerPaint = remember { Paint() }

    return drawWithContent {
        val d = drops()
        if (d.isEmpty) return@drawWithContent
        val pCx = if (d.panel.width > 1f && d.panel.height > 1f) d.panel.center.x else OFF_SCREEN
        val pCy = if (d.panel.width > 1f && d.panel.height > 1f) d.panel.center.y else OFF_SCREEN
        val pHw = (d.panel.width / 2f).coerceAtLeast(1f)
        val pHh = (d.panel.height / 2f).coerceAtLeast(1f)
        val bCx = if (d.hasButton) d.button.center.x else OFF_SCREEN
        val bCy = if (d.hasButton) d.button.center.y else OFF_SCREEN
        val bHw = (d.button.width / 2f).coerceAtLeast(1f)
        val bHh = (d.button.height / 2f).coerceAtLeast(1f)

        val maskShader = maskPair.first
        maskShader.setFloatUniform("uPanel", pCx, pCy, pHw, pHh)
        maskShader.setFloatUniform("uPanelR", d.panelRadius.coerceAtLeast(0f))
        maskShader.setFloatUniform("uButton", bCx, bCy, bHw, bHh)
        maskShader.setFloatUniform("uButtonR", d.buttonRadius.coerceAtLeast(0f))
        maskShader.setFloatUniform("uBlend", d.blend.coerceAtLeast(0f))
        maskShader.setFloatUniform("uDrawMode", 0f)
        maskShader.setFloatUniform("uPremium", if (premium) 1f else 0f)
        maskShader.setFloatUniform("uRimColor", rimColor.red, rimColor.green, rimColor.blue, rimColor.alpha)

        val rimShader = rimPair.first
        rimShader.setFloatUniform("uPanel", pCx, pCy, pHw, pHh)
        rimShader.setFloatUniform("uPanelR", d.panelRadius.coerceAtLeast(0f))
        rimShader.setFloatUniform("uButton", bCx, bCy, bHw, bHh)
        rimShader.setFloatUniform("uButtonR", d.buttonRadius.coerceAtLeast(0f))
        rimShader.setFloatUniform("uBlend", d.blend.coerceAtLeast(0f))
        rimShader.setFloatUniform("uDrawMode", 1f)
        rimShader.setFloatUniform("uPremium", if (premium) 1f else 0f)
        rimShader.setFloatUniform("uRimColor", rimColor.red, rimColor.green, rimColor.blue, rimColor.alpha)

        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(Offset.Zero, size), layerPaint)
            this@drawWithContent.drawContent()
            drawRect(brush = maskPair.second, blendMode = BlendMode.DstIn)
            canvas.restore()
        }
        if (rimColor.alpha > 0.005f) {
            drawRect(brush = rimPair.second)
        }
    }
}

@Composable
private fun Modifier.liquidDropsMaskFallback(
    drops: () -> GlassDrops,
    rimColor: Color,
): Modifier {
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
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.75.dp.toPx()),
            )
        }
    }
}
