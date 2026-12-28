#version 330 core

// The flame laid over the finished picture: round and behind the two, hidden by what stands before it; over their own bodies
// only its light on their edges and a few thin threads, and none of those before a face. Colours are as shown.

#include "../../evo_real/include/evo_common.glsl"
#include "window.glsl"

uniform sampler2D Near;
uniform sampler2D Wide;
uniform sampler2D Flame;
uniform sampler2D Glow0;
uniform sampler2D Glow1;
// the plane the flame stands in: a point of it from the eye, and which way it faces
uniform vec3 Middle;
uniform vec3 Facing;
uniform float Strength;
// 0 while the flame is golden still, 1 when it is white and blue
uniform float Cold;
uniform sampler2D Lightmap;
uniform vec2 LightAt;
// which way the eye looks, and 1 when it is the eye of the user, who stands in the flame himself
uniform vec3 Ahead;
uniform float OwnEyes;
// where the two are in the window, and one through how far the user is from the eye there (body.fsh)
uniform sampler2D Outline;
// their heads: the middle from the eye and the reach; reach 0 for none
uniform vec4 Heads[2];
// how high from the eye the user's soles are: what lies lower is the ground
uniform float Soles;

in vec2 inWindow;
out vec4 fragColor;

const vec3 COLD = vec3(0.80, 0.92, 1.00);
const vec3 WARM = vec3(1.00, 0.86, 0.60);
const vec3 BLUE_EDGE = vec3(0.40, 0.66, 1.00);
// what the user wears stands out so far, and at the edge of a limb its surface runs back so far within a point, in blocks
const float WORN = 0.14;
const float RUNS_BACK = 0.30;

// whether what is seen there, so far away, is the user and not the ground at their feet
bool isUser(vec3 p, float away) {
    if (p.y < Soles) {
        return false;
    }
    ivec2 last = textureSize(Outline, 0) - 1;
    ivec2 at = ivec2(inWindow * vec2(last + 1));
    float nearest = 0.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            nearest = max(nearest, texelFetch(Outline, clamp(at + ivec2(x, y), ivec2(0), last), 0).g);
        }
    }
    float his = 1.0 / max(nearest, 1.0e-3);
    return nearest > 0.0 && away > his - WORN && away < his + RUNS_BACK;
}

void main() {
    vec2 uv = picture(inWindow);
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
        discard;
    }
    vec4 figure = figurePoint(uv);
    vec4 scene = scenePoint(uv);
    float zf = figure.w == 0.0 ? FAR : length(figure.xyz);
    float zs = scene.w == 0.0 ? FAR : length(scene.xyz);
    bool his = figure.w > 0.0 && zf < zs + 0.004;
    vec3 p = his ? figure.xyz : scene.xyz;
    float z = min(zf, zs);
    float near = texture(Near, inWindow).r;
    float wide = texture(Wide, inWindow).r;
    vec4 flame = texture(Flame, inWindow);
    vec3 halo = texture(Glow0, inWindow).rgb * 0.30 + texture(Glow1, inWindow).rgb * 0.34;
    // before a dark sky less of it is as bright, and what is thin has to be blue there, or it is grey
    float dark = 1.0 - smoothstep(0.15, 0.80, dot(texture(Lightmap, LightAt).rgb, REC709));
    vec3 pure = flame.rgb / max(flame.a, 1.0e-3);
    flame.rgb = mix(pure, pure * pure * vec3(0.85, 0.97, 1.0), dark) * flame.a;
    halo *= mix(vec3(1.0), vec3(0.62, 0.80, 1.0), dark * Cold);
    vec3 d = rayAt(uv).d;
    float amount = Strength * mix(1.0, 0.66, dark) * mix(1.0, 0.55 * smoothstep(0.93, 0.70, dot(d, Ahead)), OwnEyes);
    // it goes out before the window ends
    vec2 inner = smoothstep(vec2(0.0), vec2(0.07), min(inWindow, 1.0 - inWindow));
    amount *= inner.x * inner.y;
    float plane = dot(Middle, Facing) / min(dot(d, Facing), -1.0e-3);
    amount *= through(pane(uv), min(z, plane));
    vec3 light;
    float cover;
    if (his || isUser(scene.xyz, zs)) {
        // the flame's light comes round their edges
        vec3 n = cross(dFdx(p), dFdy(p));
        n = dot(n, n) > 0.0 ? normalize(n) : -d;
        n = dot(n, d) > 0.0 ? -n : n;
        float turned = 1.0 - abs(dot(n, d));
        float edge = smoothstep(0.97, 0.52, near);
        float round_ = smoothstep(0.98, 0.45, wide);
        float rim = edge * (0.45 + 0.55 * turned) + round_ * turned * turned * 0.25;
        float face = 1.0;
        for (int i = 0; i < 2; i++) {
            if (Heads[i].w > 0.0) {
                face *= smoothstep(Heads[i].w * 0.75, Heads[i].w * 1.5, length(p - Heads[i].xyz));
            }
        }
        // by day less of it, or it is a white mist before them
        float thin = mix(0.62, 1.0, dark);
        vec3 burns = mix(WARM, COLD, Cold) * 0.55;
        float held = 0.40;
        if (his) {
            // Requiem is as white as the flame behind him by day: his edge is bluer there, or his legs are lost in it
            float day = (1.0 - dark) * Cold;
            burns = mix(burns, BLUE_EDGE * 0.46, day);
            held = mix(0.46, 0.60, day);
        }
        light = burns * rim * mix(his ? 1.0 : 0.80, 1.0, dark) + (flame.rgb * 0.15 * face + halo * 0.05) * thin;
        cover = rim * held * mix(his ? 1.0 : 0.80, 1.0, dark) + flame.a * 0.12 * face * thin;
    }
    else {
        float seen = smoothstep(-0.35, 0.15, z - plane);
        // before a bright sky it takes more of it to be a flame
        flame *= min(1.0 + 0.5 * (1.0 - dark), 1.0 / max(flame.a, 1.0e-3));
        light = (flame.rgb + halo * (1.0 - flame.a)) * seen;
        // the glow round it only adds, the flame itself stands before what is behind it
        cover = flame.a * seen * 0.95 + maxOf(halo) * seen * 0.35;
    }
    fragColor = vec4(min(light, 1.0), clamp(cover, 0.0, 1.0)) * amount;
}
