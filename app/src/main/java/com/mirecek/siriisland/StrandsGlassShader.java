package com.mirecek.siriisland;

/**
 * Strands lens (spec §1.1): the orb refracts the captured wallpaper with React Bits Strands' radial
 * remap and dispersion (https://reactbits.dev/animations/strands, Copyright (c) 2026 David Haz,
 * MIT + Commons Clause), then adds Strands' body, light and rim ({@link StrandsLight}). Used as a
 * RenderEffect on the backdrop ({@code uHasBackdrop} 1), as a paint without backdrop, or with
 * {@code uLightOnly} 1 as premultiplied light for the glow around the island.
 *
 * <p>Ported from React Bits Strands (https://reactbits.dev), Copyright (c) 2026 David Haz, MIT + Commons Clause.
 */
final class StrandsGlassShader {
    private StrandsGlassShader() {}

    static final String SOURCE = String.join("\n",
        StrandsLight.UNIFORMS,
        WaveStyles.UNIFORMS,
        "uniform float uN;",          // superellipse exponent (2 = orb)
        "uniform float uRefraction;",
        "uniform float uLightOnly;",
        "uniform float uEdge;",       // width of the bent rim band, 1 = default (Edge depth)
        "uniform float uCurve;",      // lens profile 0 soft dome .. 0.5 today .. 1 flat top, sharp edge
        WaveStyles.FUNCTIONS,
        StrandsLight.FUNCTIONS,
        "",
        "float superNorm(float2 q, float n) {",
        "    return pow(pow(abs(q.x), n) + pow(abs(q.y), n), 1.0 / n);",
        "}",
        "",
        "float2 remap(float2 v, float rho, float f, out float bend) {",
        "    float r = min(rho, 0.9995);",
        "    bend = pow(r, 5.17 / clamp(uEdge, 0.4, 2.0) * pow(4.0, clamp(uCurve, 0.0, 1.0) - 0.5));",
        "    float k = clamp(uRefraction, 0.0, 1.8);",
        "    float sc = (1.0 - 0.278 * k * (1.0 - bend)) * (1.0 - 0.632 * k * bend) / (1.0 - 0.278 * k);",
        "    return v * sc * f;",
        "}",
        "",
        "float2 toBackdrop(float2 u, float2 hs) {",
        "    return jellyOut(hs + float2(u.x, -u.y) * hs.x) - uOffset;",
        "}",
        "",
        // Light coordinate of an island pixel (for the footprint below).
        "float2 lensAt(float2 ip, float2 hs) {",
        "    float2 d0 = ip - hs;",
        "    float b;",
        "    return remap(float2(d0.x, -d0.y) / hs.x, superNorm(d0 / hs, uN), 1.0, b);",
        "}",
        "",
        "half4 main(float2 fc) {",
        "    float2 ip = jellyIn(fc + uOffset);",
        "    float2 hs = uSize * 0.5;",
        "    float2 d0 = ip - hs;",
        "    float rho = superNorm(d0 / hs, uN);",
        "    float2 v = float2(d0.x, -d0.y) / hs.x;",
        "    float level = clamp(uLevel, 0.0, 1.0);",
        "    float bend;",
        "    float2 u = remap(v, rho, 1.0, bend);",
        // Strands' pixel footprint is 0.5 x the screen derivative of u (dFdx/dFdy, which AGSL lacks:
        // taken from the neighbour pixels). Near the rim the refraction squeezes many light units
        // into one pixel, so the strands widen there instead of aliasing; never sharper than before.
        "    float2 fu = lensAt(jellyIn(fc + uOffset + float2(1.0, 0.0)), hs) - u;",
        "    float2 fv = lensAt(jellyIn(fc + uOffset + float2(0.0, 1.0)), hs) - u;",
        "    float fp = max(1.0 / hs.x, 0.5 * max(length(fu), length(fv)));",
        "    float ca = uDispersion * bend * specK(0.044, 0.22);",
        // Split only where the colours land at least ~1 px apart: elsewhere the extra reads show nothing.
        "    bool split = abs(ca) * rho * hs.x > 0.75;",
        "    float jit = specJit(fc);",
        "    float halo = 0.0;",
        "    float3 L = float3(0.0);",
        // Chromatic aberration: the wallpaper (7 samples) is read along the spread of the refraction and weighed
        // by the spectrum: smooth, or ClearPDF colour aberration's prism bands (Spectral). The smooth style also
        // splits the strands light (5 samples); ClearPDF splits only what is behind the glass, as ClearPDF does,
        // so the ribbon stays clean and the costly light is drawn once.
        "    if (split && uPrism < 0.5) {",
        "        for (int i = 0; i < 5; i++) {",
        "            float t = specT(i, 0.5, jit);",
        "            float b2;",
        "            float h2;",
        "            L += sceneLight(remap(v, rho, 1.0 + ca * t, b2), fp, bend, level, h2) * uSpec5[i];",
        "            if (i == 2) halo = h2;",
        "        }",
        "    } else {",
        "        L = sceneLight(u, fp, bend, level, halo);",
        "    }",
        "    L += thinkGlow(v, rho);",
        "    float3 col = grade(1.0 - exp(-L));",
        "    if (uLightOnly > 0.5) return half4(half3(col), max(col.r, max(col.g, col.b)));",
        "    float3 bg = float3(0.0);",
        "    if (uHasBackdrop > 0.5) {",
        "        float2 at = toBackdrop(u, hs);",
        "        if (uPrism > 0.5) {",
        // ClearPDF: along the refraction displacement (where the lens moved this pixel's wallpaper from), at the
        // rim where the glass bends; straight bands, as in ClearPDF's tab bar.
        "            float2 disp = (at - fc) * (0.5 * uDispersion * bend);",
        "            bg = length(disp) > 0.75 ? float3(prismSample(at, disp)) : float3(content.eval(at).rgb);",
        "        } else if (split) {",
        "            for (int i = 0; i < 7; i++) {",
        "                float t = specT(i, 1.0 / 3.0, jit);",
        "                float b3;",
        "                bg += float3(content.eval(toBackdrop(remap(v, rho, 1.0 + ca * t, b3), hs)).rgb) * uSpec7[i];",
        "            }",
        "        } else {",
        "            bg = float3(content.eval(at).rgb);",
        "        }",
        "    }",
        "    return half4(half3(orbShade(bg, col, L, halo, v, rho, bend, level)), 1.0);",
        "}");
}
