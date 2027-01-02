#version 150

// The Stand aura's mist style: a soft thin mist round the entities' silhouette, fading outward, broken by
// low-frequency noise that drifts slowly up, with no bright outer edge. Same mask, depth and target as
// stand_aura_composite; distances and noise in world blocks through uBlockScale.
// The value noise, the mask and depth reads and the search in 16 directions are those of stand_aura_composite,
// adapted from KINnao087/StandAuraFx revision 6f36008 (GPL-3.0).

uniform sampler2D uMaskTex;
uniform sampler2D uEntityDepthTex;
uniform sampler2D uSceneDepthTex;
// EntityMaskCompositeContext.findRoughOutline, where uRoughOutline is 1.
uniform sampler2D uNearestTex;
uniform vec2 uMaskSize;
uniform float uRoughOutline;
uniform vec2 uMaskUvMin;
uniform vec2 uMaskUvMax;
uniform float uAspect;
uniform float uDepthWriteAlpha;
uniform vec2 uDepthRange;

uniform vec3 uColor;
uniform float uAlpha;
uniform float uWidth;
uniform float uInner;
uniform float uPlume;
uniform float uBlockScale;
uniform vec2 uAnchor;
uniform float uTime;
uniform float uFreq;
uniform float uRise;
uniform float uWhiten;
uniform float uDepthWriteFloor;

in vec2 vUv;
out vec4 fragColor;

const float PI = 3.14159265358979323846;
const int DIRECTION_COUNT = 16;
const int STEP_COUNT = 20;
const int BISECTIONS = 4;
// In texels of the rough field: half a texel's diagonal from its middle to here, one diagonal for the pixel it names in place
// of the nearest one, and room for the jumps' own rare misses.
const float ROUGH_MARGIN = 2.5;
// As in stand_aura_composite.
const float HIDDEN_FROM_BLOCKS = 0.25;
const float MASK_THRESHOLD = 0.05;
const float VALID_DEPTH_MAX = 0.99999;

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

// Two octaves of value noise, 0 to 1.
float mistNoise(vec2 p, float seed) {
    return 0.65 * noiseValue(p + seed)
         + 0.35 * noiseValue(p * 2.03 + (seed * 1.7 + 11.3));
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

vec2 maskUv(vec2 p) {
    vec2 localUv = vec2(
        (p.x / max(uAspect, 0.0001)) * 0.5 + 0.5,
        p.y * 0.5 + 0.5
    );
    return mix(uMaskUvMin, uMaskUvMax, localUv);
}

// The other way round, for a place on the whole mask, 0 to 1.
vec2 shapeAt(vec2 uv) {
    vec2 localUv = (uv - uMaskUvMin) / (uMaskUvMax - uMaskUvMin);
    return (localUv * 2.0 - 1.0) * vec2(uAspect, 1.0);
}

bool insideAt(vec2 p) {
    return sampleMask(maskUv(p)) >= MASK_THRESHOLD;
}

float sampleEntityDepthAtShape(vec2 p) {
    float depth = sampleDepth(uEntityDepthTex, maskUv(p));
    if (depth < VALID_DEPTH_MAX) {
        return depth;
    }
    float best = 1.0;
    for (int directionIndex = 0;
            directionIndex < DIRECTION_COUNT;
            directionIndex++) {
        float angle = 2.0 * PI
            * (float(directionIndex) / float(DIRECTION_COUNT));
        vec2 direction = vec2(cos(angle), sin(angle));
        for (int stepIndex = 1; stepIndex <= 4; stepIndex++) {
            best = min(best, sampleDepth(
                uEntityDepthTex,
                maskUv(p + direction * (0.012 * float(stepIndex) / 4.0))
            ));
        }
    }
    return best;
}

void main() {
    vec2 p = vUv * 2.0 - 1.0;
    p.x *= uAspect;

    float width = max(uWidth, 0.00001);
    bool inside = insideAt(p);
    // Inside, only as far as the mist reaches in over the body's edge; outside, as far as a plume rises.
    float limit = inside ? width * uInner * 1.2 : width * (1.0 + uPlume);
    // Each pixel turns the direction set by its own fraction (interleaved gradient noise): no spokes.
    float turn = fract(52.9829189 * fract(dot(gl_FragCoord.xy - 0.5, vec2(0.06711056, 0.00583715))));

    // Where it is known how far the body is at least, the rays begin at the last step before that, and the one towards the body
    // goes first. It is only less work: the same rays meet the body at the same places, to the last bit.
    int stepsSkipped = 0;
    int firstDirection = 0;
    if (uRoughOutline > 0.5 && !inside) {
        ivec2 roughSize = textureSize(uNearestTex, 0);
        ivec2 rough = min(ivec2(vUv * vec2(roughSize)), roughSize - 1);
        vec2 pixel = floor(texelFetch(uNearestTex, rough, 0).rg * 65535.0 + 0.5);
        if (pixel.x < 0.5) {
            discard;
        }
        vec2 body = shapeAt((pixel - 0.5) / uMaskSize);
        float atLeast = distance(body, shapeAt((vec2(rough) + 0.5) / vec2(roughSize)))
            - ROUGH_MARGIN * 2.0 / float(roughSize.y);
        stepsSkipped = int(clamp(floor(atLeast / limit * float(STEP_COUNT)), 0.0, float(STEP_COUNT)));
        if (stepsSkipped == STEP_COUNT) {
            discard;
        }
        firstDirection = int(round(atan(body.y - p.y, body.x - p.x) / (2.0 * PI) * float(DIRECTION_COUNT) - turn));
    }

    float best = 1000.0;
    vec2 bestDirection = vec2(0.0);
    int bestIndex = DIRECTION_COUNT;
    for (int turnIndex = 0; turnIndex < DIRECTION_COUNT; turnIndex++) {
        // To both sides of the first in turn.
        int aside = (turnIndex + 1) / 2 * (turnIndex % 2 == 1 ? 1 : -1);
        int directionIndex = (firstDirection + aside + 2 * DIRECTION_COUNT) % DIRECTION_COUNT;
        float angle = 2.0 * PI
            * ((float(directionIndex) + turn) / float(DIRECTION_COUNT));
        vec2 direction = vec2(cos(angle), sin(angle));
        float previousDistance = limit
            * (float(stepsSkipped) / float(STEP_COUNT));
        for (int stepIndex = stepsSkipped + 1;
                stepIndex <= STEP_COUNT && previousDistance < best;
                stepIndex++) {
            float shapeDistance = limit
                * (float(stepIndex) / float(STEP_COUNT));
            if (insideAt(p + direction * shapeDistance) != inside) {
                // The mask is binary at this scale and a step spans many pixels near the camera: bisect the crossing.
                float low = previousDistance;
                float high = shapeDistance;
                for (int bisection = 0; bisection < BISECTIONS; bisection++) {
                    float middle = 0.5 * (low + high);
                    if (insideAt(p + direction * middle) != inside) {
                        high = middle;
                    }
                    else {
                        low = middle;
                    }
                }
                float hitDistance = 0.5 * (low + high);
                // Of two as near the lower one, whichever was cast first.
                if (hitDistance < best || hitDistance == best && directionIndex < bestIndex) {
                    best = hitDistance;
                    bestDirection = direction;
                    bestIndex = directionIndex;
                }
                break;
            }
            previousDistance = shapeDistance;
        }
    }

    bool found = best < 100.0;
    float signedDistance = inside
        ? -(found ? best : limit)
        : (found ? best : 1000.0);
    float u = signedDistance / width;
    // Where the nearest body point lies below, the edge faces up and the mist may rise further.
    float upward = !inside && found ? clamp(-bestDirection.y, 0.0, 1.0) : 0.0;

    vec2 blocks = (p - uAnchor) / max(uBlockScale, 0.000001);
    float flow = mistNoise(vec2(
        blocks.x * uFreq,
        (blocks.y - uTime * uRise) * uFreq
    ), 3.1);
    float plume = smoothstep(0.35, 0.8, mistNoise(vec2(
        blocks.x * uFreq * 0.6 + 7.0,
        (blocks.y - uTime * uRise * 1.4) * uFreq * 0.6
    ), 9.7));

    float outerWidth = 1.0 + uPlume * upward * plume;
    float outward = max(u, 0.0) / outerWidth;
    float coverage = u >= 0.0
        ? exp(-1.8 * outward) * (1.0 - smoothstep(0.55, 1.0, outward))
        : smoothstep(-uInner, 0.0, u);
    float alpha = clamp(
        coverage * (0.22 + 0.78 * smoothstep(0.25, 0.85, flow)) * uAlpha,
        0.0,
        1.0
    );

    float nearestEntityDepth = 1.0;
    if (inside) {
        nearestEntityDepth = sampleEntityDepthAtShape(p);
    }
    else if (found) {
        nearestEntityDepth = sampleEntityDepthAtShape(p + bestDirection * best);
    }
    float sceneDepth = sampleDepth(
        uSceneDepthTex,
        mix(uMaskUvMin, uMaskUvMax, vUv)
    );
    if (nearestEntityDepth < VALID_DEPTH_MAX) {
        alpha *= 1.0 - smoothstep(
            0.0,
            HIDDEN_FROM_BLOCKS,
            blocksAway(nearestEntityDepth) - blocksAway(sceneDepth)
        );
    }
    if (alpha <= 0.001) {
        discard;
    }
    float whiten = clamp(1.0 - max(u, 0.0) / 0.8, 0.0, 1.0) * uWhiten;
    fragColor = vec4(uColor + (vec3(1.0) - uColor) * whiten, alpha);
    // A faint mist keeps no depth: water behind it must not lose its surface round the body.
    gl_FragDepth = alpha >= max(uDepthWriteAlpha, uDepthWriteFloor)
            && nearestEntityDepth < VALID_DEPTH_MAX
        ? nearestEntityDepth
        : 1.0;
}
