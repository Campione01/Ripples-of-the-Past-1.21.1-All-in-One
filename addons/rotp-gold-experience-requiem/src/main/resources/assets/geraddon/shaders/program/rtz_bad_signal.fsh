#version 150
// The bad signal of RotP-GoldExperienceRequiem 1.2.3 by Inza (GPL-3.0), line for line.

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float ElapsedTicks;
uniform float Intensity;

in vec2 texCoord;
out vec4 fragColor;

vec3 scenePx(vec2 p) {
    vec2 uv = clamp(p, vec2(0.5), OutSize - vec2(0.5)) / OutSize;
    return texture(DiffuseSampler, uv).rgb;
}

float commonWhite(vec3 c) {
    return min(c.r, min(c.g, c.b));
}

// Separate narrow details from broad colour surfaces. A point which
// lies between its neighbours is an edge, not a glint or a fine line.
// Keep the glints in place, like a white star or a highlight on an eye.
vec3 fineDetail(vec2 p, vec3 rgb, vec2 side) {
    vec3 a = scenePx(p + side);
    vec3 b = scenePx(p - side);
    vec3 detail = rgb - clamp(rgb, min(a, b), max(a, b));
    float white = smoothstep(0.003, 0.038, commonWhite(detail));
    float bright = smoothstep(0.08, 0.39, commonWhite(rgb));
    float sparkle = smoothstep(0.018, 0.095, dot(detail, vec3(0.32, 0.49, 0.19)));
    return detail * mix(0.76, 1.0, max(white, bright * sparkle));
}

void main() {
    vec2 pixel = texCoord * OutSize;
    vec2 radius = (pixel - 0.5 * OutSize) / (0.5 * OutSize.y);
    float radialDistance = length(radius);
    float intensity = clamp(Intensity, 0.0, 1.0);
    float scale = clamp(OutSize.y / 790.0, 0.70, 1.65);

    // One short kick per rewind. A soft wave sweeps outwards, modulating
    // the red/cyan offset only: no rectangles and no cuts in the geometry.
    float kick = 1.0 - smoothstep(0.35, 3.1, abs(ElapsedTicks - 6.0));
    float waveEdge = radialDistance - 0.21 * (ElapsedTicks - 3.0);
    float wave = 1.0 - smoothstep(0.00, 0.22, abs(waveEdge));
    float beat = sin(0.34 * ElapsedTicks);
    float outside = smoothstep(0.10, 0.40, radialDistance);
    float shiftPx = 7.6 + 0.55 * beat + 4.6 * kick + 1.4 * wave;

    // Direction follows the viewport. Fade to zero at the crosshair.
    vec2 direction = vec2(1.0, 0.16 + 0.12 * beat) + 0.43 * radius;
    direction /= max(length(direction), 0.45);
    vec2 offset = direction * (shiftPx * intensity * outside * scale);
    vec2 side = vec2(-direction.y, direction.x) * 5.0 * scale;

    vec2 redAt = pixel + offset;
    vec2 cyanAt = pixel - offset * 0.80;
    vec3 center = scenePx(pixel);
    vec3 red = scenePx(redAt);
    vec3 cyan = scenePx(cyanAt);
    // A silhouette has the same contrast across two sampling radii.
    // A fine interior pattern (eyes, stripes) tends to cancel instead.
    vec3 nearContrast = red - cyan;
    vec3 farContrast = scenePx(pixel + 2.0 * offset) - scenePx(pixel - 1.6 * offset);
    float edge = smoothstep(0.045, 0.30, dot(nearContrast, farContrast));
    vec3 detail = fineDetail(pixel, center, side);
    red -= fineDetail(redAt, red, side);
    cyan -= fineDetail(cyanAt, cyan, side);

    // Preserve the green detail of the original, and return unshifted
    // highlights only once. Dark edges stay crisp even at full strength.
    vec3 split = vec3(red.r, mix(center.g - detail.g, cyan.g, 0.68), cyan.b);
    vec3 change = split + detail - center;
    change -= vec3(0.23 * dot(change, vec3(0.30, 0.59, 0.11)));
    float protect = smoothstep(0.65, 0.86, commonWhite(center));
    float amount = (0.58 + 0.35 * intensity + 0.07 * kick) * (1.0 - protect);
    amount *= mix(0.43 + 0.13 * kick, 1.0, edge);
    fragColor = vec4(center + change * amount, 1.0);
}
