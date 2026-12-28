#version 150

// The look of the preview of a noted place, premultiplied: the owner's choice "light", day and night, with the figures of
// the sample they accepted. "day" goes smoothly by the sky's light at each spot: a lantern makes no day of the night.

uniform sampler2D Blocks;
uniform float Pulse;
uniform vec2 Fog;

in vec2 uv;
in vec3 tint;
in vec3 light;
in vec3 skyLight;
in float away;
flat in int look;

out vec4 fragColor;

const int COMES_TURF = 1;
const int GOES = 2;
const int GOES_TOP = 3;
const int BECOMES = 4;
const int CLEAR = 8;

const vec3 BODY = vec3(239.0, 234.0, 223.0) / 255.0;
const vec3 GLOW = vec3(232.0, 226.0, 210.0) / 255.0;
const vec3 NIGHT = vec3(220.0, 230.0, 242.0) / 255.0;
const vec3 VEIL = vec3(226.0, 236.0, 246.0) / 255.0;
const vec3 SIDE = vec3(236.0, 242.0, 248.0) / 255.0;
const vec3 TOP = vec3(246.0, 230.0, 180.0) / 255.0;
const vec3 WARM = vec3(244.0, 232.0, 196.0) / 255.0;

// what comes back can be told from the dark
const float LEAST_LIGHT = 0.45;
// the sample laid the grain of what goes over it a little brighter than it stands there
const float GRAIN = 1.15;

float clearOfFog() {
    if (away <= Fog.x) return 1.0;
    return away < Fog.y ? 1.0 - smoothstep(Fog.x, Fog.y, away) : 0.0;
}

void main() {
    vec4 texel = texture(Blocks, uv);
    bool isClear = (look & CLEAR) != 0;
    if (texel.a < (isClear ? 0.02 : 0.5)) discard;
    int kind = look & 7;
    float day = smoothstep(0.4, 0.95, dot(skyLight, vec3(0.2126, 0.7152, 0.0722)));
    vec3 own = texel.rgb * tint;
    vec4 laid;
    if (kind == GOES || kind == GOES_TOP) {
        float veil = mix(0.16, 0.32, day) + Pulse * mix(0.03, 0.04, day);
        vec3 grain = min(own * GRAIN, 1.0) * (kind == GOES_TOP ? TOP * mix(0.08, 0.10, day) : SIDE * mix(0.05, 0.06, day));
        laid = vec4(VEIL * veil + grain, veil);
    } else {
        vec3 lit = own * max(light, vec3(LEAST_LIGHT));
        if (kind == BECOMES) {
            laid = vec4(lit * BODY * 0.45 + lit * WARM * 0.18, 0.45);
        } else {
            bool isTurf = kind == COMES_TURF;
            float body = isTurf ? 0.38 * 0.75 : 0.38;
            float added = isTurf ? 0.55 : 1.0;
            laid = vec4(lit * BODY * body + (lit * GLOW * 0.12 + NIGHT * mix(0.08, 0.0, day)) * added, body);
        }
    }
    fragColor = laid * (isClear ? texel.a : 1.0) * clearOfFog();
}
