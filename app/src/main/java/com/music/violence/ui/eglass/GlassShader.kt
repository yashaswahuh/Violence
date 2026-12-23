/*
 * Enhanced Liquid Glass.
 *
 * The optics here are an AGSL port of the fragment shader of Liquid Glass UI
 * (https://github.com/bilalgursen/liquid-glass, src/components/liquid-glass/engine.ts),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License. See NOTICE.
 * The bend, the rim light, the inner shading, the top reflection, the caustic,
 * the press lights and the melted droplets keep that shader's constants.
 *
 * What differs: the browser reads the page through mip levels and gathers its own
 * frost; here the frost is a RenderEffect blur of the backdrop made before this
 * shader runs, and the rim does not mirror its neighbours.
 */
package com.music.violence.ui.eglass

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal const val GLASS_SHADER = """
uniform shader content;
uniform float2 uSize;
uniform float2 uCenter;
uniform float2 uHalf;
uniform float4 uRadius;
uniform float4 uBlob;
uniform float2 uBlobShape;
uniform float4 uDrop1;
uniform float4 uDrop2;
uniform float4 uDrop3;
uniform float4 uDrop4;
uniform float uUnit;
uniform float uPx;
uniform float uBevel;
uniform float uBand;
uniform float uBendCurve;
uniform float uRefract;
uniform float uMag;
uniform float uDisp;
uniform float2 uRadial;
uniform float uRadialSpan;
uniform float4 uTint;
uniform float3 uSurface;
uniform float uSaturation;
uniform float4 uLook;
uniform float2 uLook2;
uniform float4 uBorder;
uniform float uBorderWidth;
uniform float4 uOutline;
uniform float uOutlineWidth;
uniform float3 uShadow;
uniform float4 uLight;
uniform float4 uGlow;
uniform float uSolid;
uniform float uEdgeClear;
uniform float uOpacity;
uniform float uBody;
// 1 where the glass is see-through only where what it samples is empty.
uniform float uKeyed;

float roundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float bodyRect(float2 p) {
    float r = p.x < 0.0 ? (p.y < 0.0 ? uRadius.x : uRadius.w) : (p.y < 0.0 ? uRadius.y : uRadius.z);
    return roundRect(p, uHalf, r);
}

float melt(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
    return mix(a, b, h) - k * h * (1.0 - h);
}

float drop(float s, float2 p, float4 d) {
    if (d.z <= 0.0) return s;
    return melt(length(p - d.xy) - d.z, s, max(d.w, 0.001));
}

float shape(float2 p) {
    float s = bodyRect(p);
    if (uBlobShape.y > 0.0) {
        s = melt(roundRect(p - uBlob.xy, uBlob.zw, uBlobShape.x), s, uBlobShape.y);
    }
    s = drop(s, p, uDrop1);
    s = drop(s, p, uDrop2);
    s = drop(s, p, uDrop3);
    s = drop(s, p, uDrop4);
    return s;
}

float3 backdrop(float2 p) {
    float4 c = float4(content.eval(clamp(p, float2(0.5), uSize - 0.5)));
    return c.rgb + (1.0 - c.a) * uSurface;
}

float3 bent(float2 p, float2 bend, float split) {
    if (dot(bend, bend) * split * split < 0.25) return backdrop(p + bend);
    return float3(
        backdrop(p + bend * (1.0 + split)).r,
        backdrop(p + bend).g,
        backdrop(p + bend * (1.0 - split)).b);
}

float dim1(float k) { return pow(clamp(k, 0.0, 1.0), 1.0 / 2.2); }
float3 dim3(float3 k) { return pow(clamp(k, 0.0, 1.0), float3(1.0 / 2.2)); }

float height(float2 p) {
    float t = pow(clamp(-shape(p) / uBevel, 0.0, 1.0), 1.0 / 1.4);
    return sqrt(1.0 - (1.0 - t) * (1.0 - t));
}

half4 main(float2 coord) {
    float2 local = coord - uCenter;
    float dist = shape(local);
    float scale = uUnit;

    float ny = local.y / uHalf.y;
    float nx = local.x / uHalf.x;

    // Drop shadow: tight and ambient, kept near the glass, faded before the layer's edge.
    float shadowA = 0.0;
    if (uShadow.x > 0.0) {
        float vFade = smoothstep(-0.1, 0.9, ny) * 0.92 + 0.08;
        float outside = smoothstep(-4.0 * scale, 14.0 * scale, dist);
        float near = 1.0 - smoothstep(-6.0 * scale, uShadow.y, shape(local - float2(0.0, uShadow.z)));
        float far = 1.0 - smoothstep(-10.0 * scale, uShadow.y * 1.5, shape(local - float2(0.0, uShadow.z * 1.6)));
        float edgeIn = min(min(coord.x, coord.y), min(uSize.x - coord.x, uSize.y - coord.y));
        float sh = clamp((near + far) * uShadow.x * vFade * outside, 0.0, 0.85) * smoothstep(0.0, 14.0 * scale + 1.0, edgeIn);
        shadowA = 1.0 - dim1(1.0 - sh);
    }

    float mask = 1.0 - smoothstep(-0.9, 0.9, dist);
    if (mask <= 0.0) return half4(0.0, 0.0, 0.0, half(shadowA * uOpacity));

    float e = max(1.25 * scale, 1.0);
    float h = height(local);
    float2 grad = float2(height(local + float2(e, 0.0)) - h, height(local + float2(0.0, e)) - h) / (e / max(scale, 0.001));
    float3 normal = normalize(float3(-grad * 42.0, 1.0));
    float depth = clamp(1.0 - h, 0.0, 1.0);
    float edge = 1.0 - smoothstep(0.0, max(uBand, 1.0), -dist);
    float2 dir = normalize(float2(shape(local + float2(e, 0.0)) - dist, shape(local + float2(0.0, e)) - dist) + 0.000001);

    float2 seen = coord;
    float3 glass;
    if (uSolid > 0.5) {
        glass = mix(uSurface, uTint.rgb, 1.0 - edge * uEdgeClear);
    } else if (uRadial.x > 0.0 || uRadial.y > 0.0) {
        float span = max(min(uHalf.x, uHalf.y) * uRadialSpan, 1.0);
        float ratio = clamp(1.0 - abs(dist) / span, 0.0, 1.0);
        float k = pow(ratio, uBendCurve) * smoothstep(1.5 * uPx, -0.5 * uPx, dist);
        float2 bend = -local / max(length(local), 0.0001) * k * uRadial;
        seen = coord + bend;
        glass = bent(coord, bend, uDisp * 0.35);
    } else {
        float2 magnified = local / (uMag * h + 1.0);
        float2 bend = -dir * uRefract * pow(edge, uBendCurve);
        seen = uCenter + magnified + bend;
        glass = bent(uCenter + magnified, bend, uDisp * 0.35);
    }
    if (uSaturation != 1.0) {
        glass = max(mix(float3(dot(glass, float3(0.2126, 0.7152, 0.0722))), glass, uSaturation), float3(0.0));
    }

    // Top reflection.
    float top = (1.0 - smoothstep(-0.05, 0.75, ny)) * (1.0 - nx * 0.12) * uLook.z * 0.6 + uLook2.y;
    glass *= dim3(float3(1.0) - float3(1.0, 1.0, 0.72) * top);

    // The tint over what shows through (the frosted resting state).
    if (uSolid < 0.5) glass = mix(glass, uTint.rgb, uTint.a);

    // Inner shading: just inside the rim, a wide band on the left, a deep ring.
    float up = clamp(-dir.y, 0.0, 1.0);
    float right = clamp(dir.x, 0.0, 1.0);
    float left = clamp(-dir.x, 0.0, 1.0);
    float down = clamp(dir.y, 0.0, 1.0);
    float inner = uLook.y;
    float innerBand = smoothstep(uBevel * -0.19, uBevel * -0.024, dist);
    glass *= dim1(1.0 - innerBand * (up + left * 0.6 + right * 0.3 + down * 0.15) * inner * 2.2);
    float deepBand = smoothstep(uBevel * -0.73, uBevel * -0.13, dist);
    glass *= dim1(1.0 - deepBand * left * inner * 2.0);
    float hx = (dist + uBevel * 0.45) / (uBevel * 0.26);
    float ring = exp(-hx * hx);
    glass *= dim1(1.0 - ring * (right * 0.9 + up * 0.5 + left * 0.4 + down * 0.3) * inner * 1.5);

    // Rim light and fresnel.
    float fresnel = pow(clamp(1.0 - normal.z, 0.0, 1.0), 6.0);
    float rimW = max(uPx * 0.6, min(scale, uPx * 1.2));
    float rimLine = 1.0 - smoothstep(0.0, rimW * 1.6, abs(dist + rimW * 1.8));
    float fy = local.y / max(30.0 * scale, 1.0);
    float studio = right * right * exp(-fy * fy) * 0.9 + down * down * 0.2 + left * left * 0.55 + up * up * 0.35;
    glass += float3(rimLine * studio * uLook.x + fresnel * right * uLook2.x * step(0.001, uLook.x));

    // The light of a press let into the glass: it brightens what is there, keeping its colour.
    if (uGlow.w > 0.0) {
        float2 gd = (local - uGlow.xy) / max(uGlow.z, 1.0);
        float glow = uGlow.w * exp(-dot(gd, gd));
        float lum = max(dot(glass, float3(0.2126, 0.7152, 0.0722)), 0.0001);
        glass *= pow(lum, 1.0 / (1.0 + glow)) / lum;
    }
    // The light every glass takes under a press: white, strongest where the press landed.
    if (uLight.w > 0.0) {
        float white = uLight.w * max(1.0 - length(local - uLight.xy) / max(uLight.z, 0.001), 0.0);
        glass = mix(glass, float3(1.0), min(white, 1.0));
    }

    // Caustic: warm light gathering inside the bottom edge.
    glass += float3(1.0, 0.92, 0.86) * smoothstep(0.72, 0.98, depth) * down * uLook.w;

    if (uBorderWidth > 0.0) {
        glass = mix(glass, uBorder.rgb, smoothstep(-uBorderWidth - 0.8, -uBorderWidth + 0.8, dist) * uBorder.a);
    }
    if (uOutlineWidth > 0.0) {
        glass = mix(glass, uOutline.rgb, smoothstep(-uOutlineWidth - 0.8, -uOutlineWidth + 0.8, dist) * uOutline.a);
    }

    glass = clamp(glass, float3(0.0), float3(1.0));
    // See-through glass (nothing sampled behind it): drawn so that over its floor colour it
    // comes out exactly as the opaque glass would, and over anything else lets that through.
    float cover = uKeyed > 0.5 ? mix(uBody, 1.0, float(content.eval(clamp(seen, float2(0.5), uSize - 0.5)).a)) : uBody;
    float3 body = cover >= 1.0 ? glass : clamp(glass - (1.0 - cover) * uSurface, float3(0.0), float3(cover));
    float4 col = mix(float4(0.0, 0.0, 0.0, shadowA), float4(body, min(cover, 1.0)), mask);
    return half4(col * uOpacity);
}
"""
