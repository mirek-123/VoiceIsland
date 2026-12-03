package com.mirecek.siriisland;

/**
 * iOS 27 glass (spec §5.3): a ball lens over the captured backdrop. The middle is barely bent and
 * lightly diffused; towards the rim the backdrop is squeezed and flipped (what is below the bubble
 * shows in its lower half) and the rim samples the wallpaper just beyond the edge. A two-sided
 * specular hairline (key light + weaker opposite light, turned by uLightRot), Fresnel brighter at
 * the sides, the strand colours along the bottom rim, Clear <-> Tinted milk, and a glow from the
 * finger. The darkened outer edge is drawn by IslandView outside the shape.
 */
final class Ios27GlassShader {
    private Ios27GlassShader() {}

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
        "    float band = clamp(uEdge, 0.4, 2.0);",
        // Biconvex profile: flat middle, steep rim.
        "    float rimK = pow(s, 6.0 / band);",
        "    float k = clamp(uRefraction, 0.0, 1.8);",
        // Ball lens on the short axis: the centre band flips vertically with depth; the rim pulls
        // the wallpaper from beyond the edge (outward along the normal).
        "    float flip = uDepth * k * smoothstep(0.15, 0.85, s) * 0.9;",
        "    float2 q = float2(p.x * (1.0 - 0.08 * k * rimK), p.y * (1.0 - 2.0 * flip));",
        "    q += nrm * (rimK * k * r * 0.55 * uDepth);",
        "    float level = clamp(uLevel, 0.0, 1.0);",
        "    float2 v = float2(p.x, -p.y) / hs.x;",
        "    float rho = clamp(1.0 + sd / r, 0.0, 1.0);",
        "    float halo;",
        "    float3 L = sceneLight(v, 1.0 / hs.x, rimK, level, halo);",
        "    L += thinkGlow(v, rho);",
        "    float3 col = grade(1.0 - exp(-L));",
        "    float3 bg = float3(0.0);",
        "    if (uHasBackdrop > 0.5) bg = float3(content.eval(jellyOut(hs + q) - uOffset).rgb);",
        // Milk: white in light mode, near-black in dark mode; tint colour overrides.
        "    float3 milk = mix(mix(float3(0.06), float3(0.96), uLight), uTintColor.rgb, uTintColor.a);",
        // Over a backdrop Clear shows it with no milk; Tinted and Glass tint add milk. Without one: the solid body.
        "    float milkAmt = uHasBackdrop > 0.5 ? clamp(uTinted * 0.92 + uTintExtra, 0.0, 1.0) : 1.0;",
        "    float3 c = mix(bg, milk, milkAmt);",
        "    c += col;",
        // Strand colours along the bottom rim (the Siri card's glowing bottom edge).
        "    float bottom = smoothstep(0.0, 1.0, nrm.y) * pow(s, 8.0);",
        "    float3 rimLight = grade(1.0 - exp(-sceneLight(float2(v.x * 0.8, 0.0), 1.0 / hs.x, 1.0, level, halo)));",
        "    c += rimLight * bottom * 0.9 * uIntro * uDepth;",
        // Two-sided specular hairline, turned by the tilt light; Fresnel brighter at the sides.
        "    float cr = cos(uLightRot);",
        "    float sr = sin(uLightRot);",
        "    float2 key = float2(cr * -0.707 + sr * -0.707, -sr * -0.707 + cr * -0.707);",   // upper left, y down; turns counter-clockwise like orbShade
        "    float facing = dot(nrm, key);",
        "    float hq = (sd + 0.9) / 0.9;",
        "    float hair = exp(-hq * hq);",
        "    float fa = max(facing, 0.0);",
        "    float fb = max(-facing, 0.0);",
        "    float spec = hair * (fa * fa + 0.45 * fb * fb);",
        "    float fres = hair * 0.35 * abs(nrm.x);",
        "    float3 specCol = mix(float3(1.0), uRimColor.rgb, uRimColor.a);",
        "    c += specCol * (spec * 1.1 + fres) * uRim;",
        // Light from the finger.
        "    float td = length(ip - uTouch.xy) / max(r, 1.0);",
        "    c += float3(1.0) * uTouch.z * 0.35 * exp(-td * td * 1.5);",
        "    return half4(half3(clamp(c, 0.0, 1.0)), 1.0);",
        "}");
}
