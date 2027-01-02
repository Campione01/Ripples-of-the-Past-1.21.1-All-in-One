#version 150

#moj_import <jojo_ripples:outline_stretch.glsl>

// Adapted from KINnao087/StandAuraFx revision 6f36008 (GPL-3.0).

uniform sampler2D uMaskTex;
uniform sampler2D uEntityDepthTex;
uniform sampler2D uSceneDepthTex;
// EntityMaskCompositeContext.findOutline: the mask pixel nearest to this texel.
uniform sampler2D uNearestTex;
// Above 0 there is no such texture, for a small body: how far to look for the outline along rays, in shape units.
uniform float uRaysReach;
uniform vec2 uMaskSize;
uniform vec2 uMaskUvMin;
uniform vec2 uMaskUvMax;

uniform float uTime;
uniform float uChaos;
uniform float uGlobalAlpha;
uniform vec2 uShapeScale;
uniform vec2 uShapeOffset;
uniform float uAspect;
uniform float uAntiAlias;
uniform float uAuraThickness;
uniform float uBaseAuraWidth;
uniform float uAuraWidthChaos;
uniform float uEdgeWarpStrength;
uniform float uNoiseScale;
uniform float uFillAlphaBase;
uniform float uFillAlphaFlow;
uniform float uCoreAlpha;
uniform float uEdgeAlphaBase;
uniform float uEdgeAlphaFlow;
uniform float uRimAlpha;
uniform vec3 uInnerColorA;
uniform vec3 uInnerColorB;
uniform vec3 uOuterColorA;
uniform vec3 uOuterColorB;
uniform vec3 uEdgeColor;
uniform vec3 uRimColor;
uniform float uInnerHighlightBase;
uniform float uInnerHighlightFlow;
uniform float uOuterHighlightBase;
uniform float uOuterHighlightFlow;
uniform float uEdgeHighlightStrength;
uniform float uDepthWriteAlpha;
uniform vec2 uDepthRange;
// The looks besides the classic one (StandAuraLook): x layers of rising waves, y fuller at the body, z fading outward. The
// classic look has 0 in each and takes no part of them.
uniform vec3 uLook;
// The body's middle and a block's size at it, in shape units: the waves are as wide and rise as fast at every distance.
uniform vec2 uAnchor;
uniform float uBlockScale;
// Where the band trails to, against the body's movement (StandAuraMotion): x to the right, y up, as long as the share of its
// width it gains there. 0 at rest, and then nothing of it is done.
uniform vec2 uTrail;

in vec2 vUv;
out vec4 fragColor;

// The widest a band can be, in halves of the screen's height.
const float WIDEST = 0.5;
const float PI = 3.14159265358979323846;
const int RAYS = 16;
const float RAY_STEP = 0.16 / 48.0;
// Rays find the outline this much too near (half a step), and a quarter of a pixel besides. The widths are set for that.
const float OUTLINE_LEAD = 0.00158;
const float OUTLINE_LEAD_PIXELS = 0.25;
// How much nearer than the body the scene is where it hides the aura wholly. Up to there the aura goes little by little: the
// ground before the feet would cut it off in a straight line. In blocks, so that a wall hides it at every distance.
const float HIDDEN_FROM_BLOCKS = 0.25;
const float MASK_THRESHOLD = 0.05;
const float VALID_DEPTH_MAX = 0.99999;
// How far the patterns lean over for the trail's length.
const float TRAIL_LEAN = 4.0;

float hashValue(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noiseValue(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    float a = hashValue(i);
    float b = hashValue(i + vec2(1.0, 0.0));
    float c = hashValue(i + vec2(0.0, 1.0));
    float d = hashValue(i + vec2(1.0, 1.0));
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(a, b, u.x)
         + (c - a) * u.y * (1.0 - u.x)
         + (d - b) * u.x * u.y;
}

float fbm(vec2 p) {
    float value = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 5; i++) {
        value += amplitude * noiseValue(p);
        p *= 2.0;
        amplitude *= 0.5;
    }
    return value;
}

float sampleMask(vec2 uv) {
    if (uv.x < 0.0 || uv.x > 1.0
            || uv.y < 0.0 || uv.y > 1.0) {
        return 0.0;
    }
    vec4 maskColor = texture(uMaskTex, uv);
    return max(
        maskColor.a,
        max(maskColor.r, max(maskColor.g, maskColor.b))
    );
}

float sampleDepth(sampler2D depthTexture, vec2 uv) {
    if (uv.x < 0.0 || uv.x > 1.0
            || uv.y < 0.0 || uv.y > 1.0) {
        return 1.0;
    }
    return texture(depthTexture, uv).r;
}

// The distance a depth stands for (EntityMaskPostEffect.DepthRange).
float blocksAway(float depth) {
    return uDepthRange.x / ((1.0 - depth) + depth * uDepthRange.y);
}

// How far a tongue of flame licks out, 0 to 1: round between the tips and pointed at them, a large one and a small on it.
float lick(float phase, float side, float later) {
    vec2 swing = sin(vec2(phase - later, phase * 2.0 - later * 1.7 + side + 0.8));
    vec2 tips = 1.0 - sqrt(swing * swing + vec2(0.012, 0.02));
    return clamp(0.68 * tips.x + 0.32 * tips.y, 0.0, 1.0);
}

vec2 effectCoordinates(vec2 p) {
    vec2 defaultScale = vec2(0.42, 0.68);
    vec2 relativeScale = max(
        abs(uShapeScale / defaultScale),
        vec2(0.0001)
    );
    vec2 relativeOffset = uShapeOffset - vec2(0.0, 0.05);
    return (p - relativeOffset) / relativeScale;
}

// From beside the body to its outline, by the trail's stretch, NONE where no ray meets it within reach; nearest is the pixel of
// the body it met.
const float NONE = 1000.0;
float alongRays(out ivec2 nearest) {
    float best = NONE;
    nearest = ivec2(0);
    for (int ray = 0; ray < RAYS; ray++) {
        float angle = 2.0 * PI * float(ray) / float(RAYS);
        vec2 direction = 0.5 * vec2(cos(angle) / max(uAspect, 0.0001), sin(angle));
        float stretch = 1.0;
        if (uTrail != vec2(0.0)) {
            stretch = stretchToward(-vec2(cos(angle), sin(angle)), uTrail);
        }
        float before = 0.0;
        float maskBefore = 0.0;
        // Never past what another ray has found: a later hit would be farther.
        while (before < min(uRaysReach, best * stretch)) {
            float away = before + RAY_STEP;
            vec2 at = vUv + direction * away;
            float mask = sampleMask(at);
            if (mask >= MASK_THRESHOLD) {
                float found = mix(before, away, clamp((MASK_THRESHOLD - maskBefore) / max(mask - maskBefore, 0.0001), 0.0, 1.0));
                found /= stretch;
                if (found < best) {
                    best = found;
                    nearest = ivec2(at * uMaskSize);
                }
                break;
            }
            before = away;
            maskBefore = mask;
        }
    }
    return best;
}

// The body's depth where the outline is nearest. The nearest pixel's own jumps from one step of a slanting outline to the
// next: where the outline runs away from the eye along the ground, as a foot's does, each jump was a stripe in what the
// ground hides. So it goes on from there toward the pixels that are nearest a little to both sides.
float outlineDepth(ivec2 nearest, float nearestDepth) {
    vec2 texelsPerPixel = vec2(textureSize(uNearestTex, 0)) / uMaskSize;
    vec2 outward = vUv * uMaskSize - (vec2(nearest) + 0.5);
    float away = max(length(outward), 0.5);
    // The steps that are seen from farther away are longer.
    vec2 sideways = vec2(-outward.y, outward.x) / away * (4.0 + 2.0 * sqrt(away)) * texelsPerPixel;
    float depth = nearestDepth;
    for (int side = -1; side <= 1; side += 2) {
        ivec2 texel = clamp(ivec2(gl_FragCoord.xy + float(side) * sideways), ivec2(0), textureSize(uNearestTex, 0) - 1);
        ivec2 beside = ivec2(floor(texelFetch(uNearestTex, texel, 0).rg * 65535.0 + 0.5)) - 1;
        if (beside.x < 0 || any(greaterThanEqual(beside, ivec2(uMaskSize)))) {
            continue;
        }
        float besideDepth = texelFetch(uEntityDepthTex, beside, 0).r;
        if (besideDepth < VALID_DEPTH_MAX) {
            vec2 way = vec2(beside - nearest);
            depth += clamp(dot(outward, way) / max(dot(way, way), 1.0), 0.0, 1.0) * (besideDepth - nearestDepth);
        }
    }
    return depth;
}

void main() {
    float chaos = clamp(uChaos, 0.0, 1.0);
    vec2 p = vUv * 2.0 - 1.0;
    p.x *= uAspect;

    // On the body there is no band.
    if (sampleMask(vUv) >= MASK_THRESHOLD) {
        discard;
    }
    float distanceToMask = NONE;
    ivec2 nearest;
    if (uRaysReach > 0.0) {
        distanceToMask = alongRays(nearest);
    }
    else {
        // The nearest pixel's index + 1, 0 where there is none within reach.
        vec2 nearestPlace = floor(texelFetch(uNearestTex, ivec2(gl_FragCoord.xy), 0).rg * 65535.0 + 0.5);
        nearest = ivec2(nearestPlace) - 1;
        if (nearestPlace.x > 0.5) {
            float pixelsAway = distance(vUv * uMaskSize, nearestPlace - 0.5);
            distanceToMask = max(
                (pixelsAway - OUTLINE_LEAD_PIXELS) * 2.0 / uMaskSize.y - OUTLINE_LEAD,
                0.0
            );
            if (uTrail != vec2(0.0)) {
                distanceToMask /= stretchToward(vUv * uMaskSize - (nearestPlace - 0.5), uTrail);
            }
        }
    }
    if (distanceToMask > WIDEST) {
        discard;
    }
    float nearestEntityDepth = texelFetch(uEntityDepthTex, min(nearest, ivec2(uMaskSize) - 1), 0).r;
    float antiAlias = max(uAntiAlias, 0.0001);
    float widest = WIDEST;
    if (uTrail != vec2(0.0)) {
        // From here on the distance is the stretched one, and the band's widths are as at rest.
        widest /= 1.0 + length(uTrail);
        // The farther out, the more of the patterns comes from ahead: their tongues lean back.
        p -= uTrail * TRAIL_LEAN * distanceToMask;
    }
    vec2 q = effectCoordinates(p) * mix(
        uNoiseScale,
        uNoiseScale * 1.25,
        chaos
    );

    float n1 = fbm(
        q + vec2(
            0.0,
            -uTime * mix(1.6, 1.8, chaos)
        )
    );
    float n2 = fbm(
        q * mix(1.7, 1.9, chaos)
        + vec2(
            2.7,
            -uTime * mix(2.8, 3.2, chaos)
        )
    );
    float n3 = fbm(vec2(
        q.x * mix(0.8, 0.9, chaos)
            - uTime * mix(0.7, 0.9, chaos),
        q.y * mix(2.4, 2.8, chaos)
            - uTime * mix(1.9, 2.3, chaos)
    ));
    float n4 = fbm(
        q * mix(2.2, 3.4, chaos)
        + vec2(
            -uTime * mix(2.8, 4.5, chaos),
            uTime * mix(1.2, 2.0, chaos)
        )
    );

    float flow = clamp(
        mix(0.45, 0.30, chaos) * n1
        + mix(0.35, 0.25, chaos) * n2
        + mix(0.20, 0.20, chaos) * n3
        + mix(0.00, 0.25, chaos) * n4,
        0.0,
        1.0
    );
    float tonguePower = mix(2.5, 5.0, chaos);
    float tongue1 = pow(
        0.5 + 0.5 * sin(
            p.y * mix(34.0, 52.0, chaos)
            + uTime * mix(7.0, 11.0, chaos)
            + flow * mix(7.0, 12.0, chaos)
        ),
        tonguePower
    );
    float tongue2 = pow(
        0.5 + 0.5 * sin(
            p.x * mix(20.0, 34.0, chaos)
            - uTime * mix(5.0, 8.0, chaos)
            + flow * mix(8.0, 10.0, chaos)
        ),
        tonguePower
    );
    float tongue3 = pow(
        0.5 + 0.5 * sin(
            (p.x + p.y) * mix(26.0, 40.0, chaos)
            + uTime * mix(5.5, 9.0, chaos)
            + flow * mix(6.0, 9.0, chaos)
        ),
        mix(2.8, 6.0, chaos)
    );
    float tongue = max(max(tongue1, tongue2), tongue3);

    float jagged = smoothstep(
        mix(0.25, 0.40, chaos),
        mix(0.85, 0.92, chaos),
        flow * mix(0.85, 0.75, chaos)
            + tongue * mix(0.40, 0.75, chaos)
    );
    jagged = pow(jagged, mix(1.0, 1.35, chaos));

    float spikePulse = (
        mix(0.012, 0.020, chaos) * tongue1
        + mix(0.010, 0.018, chaos) * tongue2
        + mix(0.008, 0.016, chaos) * tongue3
    ) * uAuraThickness;
    float auraWidth =
        mix(uBaseAuraWidth, uBaseAuraWidth * 0.80, chaos)
        + mix(
            uAuraWidthChaos * 0.54,
            uAuraWidthChaos,
            chaos
        ) * jagged
        + spikePulse
        + mix(
            0.000,
            uAuraWidthChaos * 0.36,
            chaos
        ) * smoothstep(0.55, 0.95, n4);
    float edgeWarp =
        mix(0.000, uEdgeWarpStrength, chaos) * (n4 - 0.5)
        + mix(
            0.000,
            uEdgeWarpStrength * 0.8,
            chaos
        ) * (tongue - 0.5);
    float shellPosition = min(auraWidth + edgeWarp, widest - antiAlias);
    float layerTone = 1.0;
    if (uLook.x > 0.0) {
        vec2 blocks = (p - uAnchor) / uBlockScale;
        // Later the farther out, so that the tips point upward.
        float phase = PI * (
            blocks.y * 1.25
            - distanceToMask / uBlockScale * 1.3
            - uTime * 1.15
            + 0.34 * sin(blocks.x * 5.2 + uTime * 1.1)
            + (n1 - 0.5) * 0.8
        );
        float side = blocks.x * 2.6;
        // The waves only take away from the width: StandAuraMaskCompositor.bandReach holds for them too.
        float full = shellPosition;
        shellPosition = full * mix(1.0, 0.40 + 0.60 * lick(phase, side, 0.0), uLook.x);
        float middleLayer = min(full * (0.22 + 0.42 * lick(phase, side, 0.55)), shellPosition * 0.74);
        float innerLayer = min(full * (0.09 + 0.26 * lick(phase, side, 1.10)), middleLayer * 0.62);
        float soft = max(1.2 * antiAlias, full * 0.03);
        // Layers finer than the target can hold would flicker: far away there is one.
        float clear = uLook.x * smoothstep(5.0 * antiAlias, 11.0 * antiAlias, shellPosition);
        layerTone += clear * (
            0.34 * (1.0 - smoothstep(middleLayer - soft, middleLayer + soft, distanceToMask))
            + 0.38 * (1.0 - smoothstep(innerLayer - soft, innerLayer + soft, distanceToMask))
            - 0.40
        );
    }

    float outerMask = 1.0 - smoothstep(
        shellPosition - antiAlias,
        shellPosition + antiAlias,
        distanceToMask
    );
    float innerCut =
        smoothstep(0.0005, 0.006, distanceToMask);
    float auraBand = outerMask
        * innerCut
        * step(0.0, distanceToMask);
    float bandStart = 0.0005;
    float bandEnd = max(
        shellPosition,
        bandStart + 0.001
    );
    float bandPosition = clamp(
        (distanceToMask - bandStart)
            / (bandEnd - bandStart),
        0.0,
        1.0
    );
    float rim = auraBand
        * (1.0 - smoothstep(0.00, 0.28, bandPosition));
    float outerEdge = auraBand
        * smoothstep(0.45, 1.00, bandPosition);
    float wisps = smoothstep(
        0.20,
        0.95,
        flow * 0.85 + tongue * 0.30
    );

    float fillAlpha = auraBand
        * (uFillAlphaBase + uFillAlphaFlow * wisps);
    float movingCoreAlpha = auraBand
        * smoothstep(0.55, 1.00, flow)
        * uCoreAlpha;
    float edgeAlpha = outerEdge
        * (uEdgeAlphaBase + uEdgeAlphaFlow * wisps);
    float innerRimAlpha = rim * uRimAlpha;
    float colorPosition =
        smoothstep(0.05, 1.00, bandPosition);
    if (uLook != vec3(0.0)) {
        if (uLook.x > 0.0) {
            edgeAlpha = auraBand
                * smoothstep(mix(0.45, 0.70, uLook.x), 1.00, bandPosition)
                * (uEdgeAlphaBase + uEdgeAlphaFlow * wisps);
        }
        float glow = auraBand * uFillAlphaBase * uLook.y
            * (1.0 - smoothstep(0.00, 0.90, bandPosition));
        float outward = 1.0 - uLook.z * smoothstep(0.10, 1.00, bandPosition);
        fillAlpha = (fillAlpha * layerTone + glow) * outward;
        movingCoreAlpha *= outward;
        edgeAlpha *= outward;
    }

    vec3 auraInnerColor = mix(
        uInnerColorA,
        uInnerColorB,
        flow
    );
    auraInnerColor = mix(
        auraInnerColor,
        uRimColor,
        clamp(
            uInnerHighlightBase
                + uInnerHighlightFlow * wisps,
            0.0,
            1.0
        )
    );
    vec3 auraOuterColor = mix(
        uOuterColorA,
        uOuterColorB,
        clamp(
            uOuterHighlightBase
                + uOuterHighlightFlow * wisps,
            0.0,
            1.0
        )
    );
    vec3 auraFillColor = mix(
        auraInnerColor,
        auraOuterColor,
        colorPosition
    );
    vec3 finalEdgeColor = mix(
        auraFillColor,
        uEdgeColor,
        smoothstep(0.55, 1.00, bandPosition)
            * uEdgeHighlightStrength
    );

    vec3 color = auraFillColor;
    color += auraFillColor * movingCoreAlpha * 0.8;
    color = mix(
        color,
        finalEdgeColor,
        clamp(edgeAlpha, 0.0, 1.0)
    );
    color = mix(
        color,
        uRimColor,
        clamp(innerRimAlpha, 0.0, 1.0)
    );
    float alpha = clamp(
        fillAlpha
        + movingCoreAlpha
        + edgeAlpha
        + innerRimAlpha,
        0.0,
        1.0
    ) * uGlobalAlpha;

    float sceneDepth = sampleDepth(
        uSceneDepthTex,
        mix(uMaskUvMin, uMaskUvMax, vUv)
    );
    if (nearestEntityDepth < VALID_DEPTH_MAX) {
        float bodyDepth = uRaysReach > 0.0 ? nearestEntityDepth : outlineDepth(nearest, nearestEntityDepth);
        alpha *= 1.0 - smoothstep(
            0.0,
            HIDDEN_FROM_BLOCKS,
            blocksAway(bodyDepth) - blocksAway(sceneDepth)
        );
    }
    if (alpha <= 0.001) {
        discard;
    }
    fragColor = vec4(color, alpha);
    // Kept only when the aura joins the world before translucent terrain (the depth test is off otherwise).
    gl_FragDepth = alpha >= uDepthWriteAlpha && nearestEntityDepth < VALID_DEPTH_MAX
        ? nearestEntityDepth
        : 1.0;
}
