#version 150

// Silver Chariot's burning blade (RapierFlames): one tongue of flame per quad, or the glow round the blade.
// UV0: x across the quad from -1 to 1, y from the flame's foot (0) to its tip (1); the glow's y runs -1 to 1 as well.
// Color: red the flame's seed, green above one half for the glow, alpha how strongly it burns.
// The output is premultiplied: the cores cover what lies behind them, the fringes and the glow add light.

#moj_import <fog.glsl>

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float GameTime;

in float vertexDistance;
in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 s = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), s.x),
            mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), s.x), s.y);
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += amplitude * noise(p);
        p = p * 2.03 + vec2(17.1, 9.2);
        amplitude *= 0.5;
    }
    return sum;
}

vec3 flameColor(float heat) {
    vec3 color = mix(vec3(0.5, 0.05, 0.01), vec3(1.0, 0.33, 0.03), smoothstep(0.0, 0.4, heat));
    color = mix(color, vec3(1.0, 0.72, 0.2), smoothstep(0.4, 0.75, heat));
    return mix(color, vec3(1.0, 0.96, 0.82), smoothstep(0.75, 1.0, heat));
}

void main() {
    float seconds = GameTime * 1200.0;
    float seed = vertexColor.r * 255.0;
    float strength = vertexColor.a;
    float fog = linear_fog_fade(vertexDistance, FogStart, FogEnd) * ColorModulator.a;
    vec2 uv = texCoord0;
    if (vertexColor.g > 0.5) {
        float flicker = 0.8 + 0.2 * noise(vec2(seconds * 7.0, seed));
        float glow = exp(-dot(uv, uv) * 3.5) * flicker * strength * fog;
        if (glow < 0.002) {
            discard;
        }
        fragColor = vec4(vec3(1.0, 0.45, 0.12) * glow * 0.5, glow * 0.05);
        return;
    }
    // each tongue licks up and falls back on its own, so the blade's flames never stand in an even row
    float reach = 0.62 + 0.38 * noise(vec2(seed * 0.73, seconds * 2.3));
    float y = uv.y / reach;
    if (y > 1.0) {
        discard;
    }
    float sway = (fbm(vec2(y * 1.8 - seconds * 1.4, seed * 3.7)) - 0.5) * 0.7 * y;
    float x = uv.x - sway;
    float width = mix(0.95, 0.2, pow(y, 1.1));
    float tongues = fbm(vec2(x * 2.4 + seed * 11.0, y * 3.2 - seconds * 3.4));
    float body = 1.0 - abs(x) / width + (tongues - 0.5) * 1.2 - y * 0.45;
    // the upper part tears into ragged tongues rather than thinning to a point
    body -= smoothstep(0.3, 1.0, y) * (1.0 - tongues) * 0.9;
    float alpha = smoothstep(0.0, 0.35, body) * smoothstep(0.0, 0.14, uv.y) * (1.0 - smoothstep(0.8, 1.0, y))
            * strength * fog;
    if (alpha < 0.004) {
        discard;
    }
    float heat = clamp(body * 1.25 + (1.0 - y) * 0.3 - 0.15, 0.0, 1.0);
    fragColor = vec4(flameColor(heat) * alpha, alpha * 0.85);
}
