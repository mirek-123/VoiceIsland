package com.mirecek.siriisland;

/**
 * iOS 27 glass (spec §5.3), after Apple's "Meet Liquid Glass" lensing: the middle shows the backdrop
 * almost unchanged (a slight magnification, lightly diffused and saturated by IslandView's effect
 * chain); the bending happens only in a thin rim band, smooth and continuous, which pulls the
 * wallpaper from just beyond the edge so the rim shows a compressed, mirrored sliver of what is
 * outside. A crisp two-sided specular hairline (key light top left, weaker opposite, turned by
 * uLightRot), the Siri strands as a clean ribbon in the middle (never sampled through the bent rim)
 * with a soft glow along the bottom rim, Clear <-> Tinted milk, and a glow from the finger. The
 * dark outline just outside the edge is drawn by IslandView.
 */
final class Ios27GlassShader {
    private Ios27GlassShader() {}

    /** Backdrop magnification in the middle, and the rim band as a fraction of the capsule radius. */
    static final float MAGNIFY = 1.05f;
    static final float RIM_BAND = 0.30f;

    static final String SOURCE = String.join("\n",
        StrandsLight.UNIFORMS,
        WaveStyles.UNIFORMS,
        "uniform float uRefraction;",  // Refraction slider, 1 = default
        "uniform float uEdge;",        // Edge depth slider, 1 = default
        "uniform float uDepth;",       // lens depth 0..1 (grows with the bubble's size)
        "uniform float uTinted;",      // 0 Clear .. 1 Tinted
        "uniform float uTintExtra;",   // Glass tint above the Clear body, 0..1 (extra milk over the backdrop)
        "uniform float4 uTouch;",      // xy touch point (island px), z glow 0..1
        WaveStyles.FUNCTIONS,
        StrandsLight.FUNCTIONS,
        "",
        "float sdCapsule(float2 p, float2 hs) {",
        "    float r = hs.y;",
        "    return length(float2(max(abs(p.x) - (hs.x - r), 0.0), p.y)) - r;",
        "}",
        "",
        "half4 main(float2 fc) {",
        "    float2 ip = jellyIn(fc + uOffset);",
        "    float2 hs = uSize * 0.5;",
        "    float2 p = ip - hs;",
        "    float r = hs.y;",
        "    float sd = sdCapsule(p, hs);",
        "    float2 onAxis = float2(clamp(p.x, -(hs.x - r), hs.x - r), 0.0);",
        "    float2 nrm = (p - onAxis) / max(length(p - onAxis), 1e-4);",   // outward normal
        "    float s = clamp(1.0 + sd / r, 0.0, 1.0);",                      // 0 centre line .. 1 rim
        // Rim band: u 0 at the edge .. 1 at the band's inner side. The displacement falls from the
        // edge inwards with the slope of a convex edge, steeply at first, so the outermost sliver
        // mirrors what lies just outside and the band joins the flat middle with no seam.
        "    float band = r * " + RIM_BAND + " * clamp(uEdge, 0.4, 2.0);",
        "    float u = clamp(-sd / band, 0.0, 1.0);",
        "    float t1 = 1.0 - u;",
        "    float k = clamp(uRefraction, 0.0, 1.8) * mix(0.7, 1.0, uDepth);",
        "    float D = k * band * (0.5 * t1 * t1 + 0.6 * pow(t1, 5.0));",
        "    float2 q = p / " + MAGNIFY + " + nrm * D;",
        "    float level = clamp(uLevel, 0.0, 1.0);",
        // Strands light: the plain, unrefracted ribbon.
        "    float2 v = float2(p.x, -p.y) / hs.x;",
        "    float rho = clamp(1.0 + sd / r, 0.0, 1.0);",
        "    float halo;",
        "    float3 L = sceneLight(v, 1.0 / hs.x, 0.0, level, halo);",
        "    L += thinkGlow(v, rho);",
        "    float3 col = grade(1.0 - exp(-L));",
        // Keep the glow a clean horizontal ribbon: fade it away from the ribbon line and near the rim.
        "    float y0 = (uCenter - 0.5) * uSize.y;",
        "    float ry = (p.y - y0) / (0.26 * uSize.y);",
        "    float ribbon = exp(-ry * ry) * (1.0 - 0.8 * smoothstep(0.6, 0.95, s));",
        "    col *= mix(ribbon, 1.0, uThink);",
        "    float3 bg = float3(0.0);",
        // Chromatic aberration in the rim band: smooth, 5 samples spread along the displacement, or ClearPDF's
        // (Spectral.PRISM): straight prism bands along the rim's displacement.
        "    if (uHasBackdrop > 0.5) {",
        "        float2 at = jellyOut(hs + q) - uOffset;",
        "        float cc = uDispersion * 0.45;",
        "        if (uPrism > 0.5) {",
        "            float2 disp = (at - (jellyOut(hs + p / " + MAGNIFY + ") - uOffset)) * (0.5 * uDispersion);",
        "            bg = length(disp) > 0.75 ? float3(prismSample(at, disp)) : float3(content.eval(at).rgb);",
        "        } else if (D > 0.5 && cc > 0.002) {",
        "            float jit = specJit(fc);",
        "            for (int i = 0; i < 5; i++) {",
        "                float t = specT(i, 0.5, jit);",
        "                float2 qi = p / " + MAGNIFY + " + nrm * (D * (1.0 + cc * t));",
        "                bg += float3(content.eval(jellyOut(hs + qi) - uOffset).rgb) * uSpec5[i];",
        "            }",
        "        } else {",
        "            bg = float3(content.eval(at).rgb);",
        "        }",
        "    }",
        // Milk: white in light mode, near-black in dark mode, tinted by the tint colour (never replaced by it).
        "    float3 milk = mix(mix(float3(0.06), float3(0.96), uLight),",
        "        mix(uTintColor.rgb * 0.45, uTintColor.rgb, uLight), uTintColor.a * uTintK * mix(1.0, 0.6, uLight));",
        // Over a backdrop Clear shows it with no milk; Tinted and Glass tint add milk. Without one: the solid body.
        "    float milkAmt = uHasBackdrop > 0.5 ? clamp(uTinted * 0.92 + uTintExtra, 0.0, 1.0) : 1.0;",
        "    float3 c = mix(bg, milk, milkAmt);",
        "    c += col * 0.7;",
        // The bottom rim picks up the strand colours as one smooth glow (blue, cyan, white, orange across).
        "    float bottom = smoothstep(0.0, 1.0, nrm.y) * pow(s, 6.0);",
        "    float gx = clamp(0.5 + 0.5 * p.x / max(hs.x - r, 1.0) * 0.8, 0.0, 1.0);",
        "    float3 glowCol = mix(uColors[5], uColors[4], sstep(0.0, 0.3, gx));",
        "    glowCol = mix(glowCol, uColors[3], sstep(0.3, 0.55, gx));",
        "    glowCol = mix(glowCol, uColors[1], sstep(0.55, 0.85, gx));",
        "    c += grade(glowCol) * bottom * 0.55 * uIntro * uDepth * clamp(uIntensity, 0.0, 1.5);",
        // Two-sided specular hairline, turned by the tilt light; a faint wider sheen on the lit side.
        "    float cr = cos(uLightRot);",
        "    float sr = sin(uLightRot);",
        "    float2 key = float2(cr * -0.707 + sr * -0.707, -sr * -0.707 + cr * -0.707);",   // upper left, y down; turns counter-clockwise like orbShade
        "    float facing = dot(nrm, key);",
        "    float hq = (sd + 1.1) / 0.9;",
        "    float hair = exp(-hq * hq);",
        "    float wq = sd / 7.0;",
        "    float sheen = exp(-wq * wq);",
        "    float fa = max(facing, 0.0);",
        "    float fb = max(-facing, 0.0);",
        "    float lit = fa * fa + 0.4 * fb * fb;",
        "    float3 specCol = mix(float3(1.0), uRimColor.rgb, uRimColor.a);",
        "    c += specCol * (hair * (0.2 + 0.9 * lit) + sheen * 0.12 * fa * fa) * uRim;",
        // Light from the finger.
        "    float td = length(ip - uTouch.xy) / max(r, 1.0);",
        "    c += float3(1.0) * uTouch.z * 0.35 * exp(-td * td * 1.5);",
        "    return half4(half3(clamp(c, 0.0, 1.0)), 1.0);",
        "}");
}
