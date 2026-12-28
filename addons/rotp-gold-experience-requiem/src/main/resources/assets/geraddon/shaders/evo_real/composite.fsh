#version 330 core

// The picture with the figure in it, the wound's light and that of the flame round the two on both, and over them what
// glows, the light in the haze and its bloom, in linear light and along the soul's curve.

#include "evo_common.glsl"

uniform sampler2D Scene;
uniform sampler2D Colour;
uniform sampler2D Facing;
uniform sampler2D Air;
uniform sampler2D Shafts;
uniform sampler2D Bloom0;
uniform sampler2D Bloom1;
uniform sampler2D Bloom2;
uniform vec2 AirSize;
// 1 when the figure is drawn here, 0 when the Stand's own renderer has drawn it already
uniform float Drawn;
// 1: the figure alone goes into the world, with its depth, before water and glass are drawn over it; 2: it is in the picture
// already, lit, and only what shines and hangs in the air is still to come; 0: all of it at once
uniform int World;
uniform float Opacity;
uniform float Strength;
uniform float ShaftLight;
uniform vec4 Face;
// by day alone, 0 to 1: more light in the cracks, and more of the wound's light on what he holds over it
uniform float Clear;
uniform float Reflex;
// how much of the flame there is that evo_air draws round the two, 0 to 1 how far it has gone from gold to white, and the
// feet of both
uniform float Flame;
uniform float Cold;
uniform vec3 User;
uniform vec3 Stand;
// the world's light on the figure: the lightmap (its colours as shown, not linear) and vanilla's two directions
uniform sampler2D Lightmap;
uniform vec2 LightAt;
uniform vec3 Sky0;
uniform vec3 Sky1;

in vec2 uv;
out vec4 fragColor;

const vec3 COLD = vec3(0.72, 0.87, 1.00);

vec3 linear(vec3 c) {
    return pow(max(c, 0.0), vec3(2.2));
}

// what hangs in the air, from its smaller target, by the points that lie about as far away as this one
vec4 air(vec2 uv, float stop) {
    vec2 at = uv * AirSize - 0.5;
    vec2 base = floor(at);
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (int y = -1; y <= 2; y++) {
        for (int x = -1; x <= 2; x++) {
            vec2 q = (base + vec2(x, y) + 0.5) / AirSize;
            vec4 f = figurePoint(q);
            vec4 s = scenePoint(q);
            float z = min(f.w == 0.0 ? FAR : length(f.xyz), s.w == 0.0 ? FAR : length(s.xyz));
            vec2 off = abs(base + vec2(x, y) - at) / 2.0;
            float w = (1.0 - off.x) * (1.0 - off.y) * exp(-min(abs(z - stop), 40.0) / (0.03 * stop + 0.04)) + 1.0e-5;
            sum += texture(Air, q) * w;
            weights += w;
        }
    }
    return sum / weights;
}

// 1 where the figure ends against something farther away: a rim that the light behind it catches
float rim(float zf) {
    // up to about three hundredths of a block from the edge, whatever the distance
    float wide = 0.028 * length(ViewProj[1].xyz) * 0.5 / max(zf, 0.3);
    float edge = 0.0;
    for (int k = 0; k < 12; k++) {
        float angle = float(k & 3) * 1.5707963 + float(k >> 2) * 0.52;
        vec2 q = uv + vec2(cos(angle) * FrameSize.y / FrameSize.x, sin(angle)) * wide * (float((k >> 2) + 1) / 3.0);
        vec4 f = figurePoint(q);
        edge += smoothstep(0.06, 0.2, (f.w == 0.0 ? zf + 1.0 : length(f.xyz)) - zf);
    }
    return smoothstep(0.0, 7.0, edge);
}

float nearBody(vec3 p, vec3 feet) {
    float h = clamp(p.y - feet.y, 0.1, 1.85);
    return smoothstep(0.75, 0.25, length(p - feet - vec3(0.0, h, 0.0)));
}

void main() {
    vec3 scene = linear(texelFetch(Scene, ivec2(gl_FragCoord.xy), 0).rgb);
    vec4 figure = figurePoint(uv);
    vec4 back = scenePoint(uv);
    vec3 across = cross(dFdx(back.xyz), dFdy(back.xyz));
    float zf = figure.w == 0.0 ? FAR : length(figure.xyz);
    float zb = back.w == 0.0 ? FAR : length(back.xyz);
    bool seen = figure.w > 0.0 && zf < zb + 0.004;
    bool lit = seen && World == 2;
    gl_FragDepth = texelFetch(FigureDepth, ivec2(gl_FragCoord.xy), 0).r;
    vec4 colour = texture(Colour, uv);
    vec4 facing = texture(Facing, uv);
    vec3 result = scene;
    vec3 p = back.xyz;
    vec3 n = vec3(0.0, 1.0, 0.0);
    // what a surface is painted in: the picture without the daylight on it, never brighter than pale stone
    vec3 shownDay = texture(Lightmap, LightAt).rgb;
    vec3 day = linear(shownDay);
    float bright = smoothstep(0.35, 0.85, dot(shownDay, REC709));
    vec3 paint = scene * min(1.0 / max(dot(day, REC709), 0.01), 0.38 / max(dot(scene, REC709), 1.0e-4));
    float glowing = 0.0;
    float edge = 0.0;
    vec3 own = vec3(0.0);
    if (seen) {
        p = figure.xyz;
        n = normalize(facing.xyz);
        paint = linear(colour.rgb);
        glowing = facing.a >= OWN_LIGHT ? 0.0 : facing.a;
        own = facing.a >= OWN_LIGHT ? paint * (facing.a - OWN_LIGHT) : vec3(0.0);
        float sky = min(1.0, (max(dot(Sky0, n), 0.0) + max(dot(Sky1, n), 0.0)) * 0.6 + 0.4);
        // drawn here at the Stand's own opacity; else only the cracks are painted over him
        float there = Drawn > 0.5 ? Opacity * colour.a : colour.a;
        // the Stand itself is laid over the picture as the game lays it, in the values shown: in linear light a bright sky
        // would come through it with twice its share
        vec3 body = colour.rgb * shownDay * sky;
        result = lit ? scene : Drawn > 0.5 ? linear(mix(texelFetch(Scene, ivec2(gl_FragCoord.xy), 0).rgb, body, there)) : mix(scene, linear(body), there);
        paint = Drawn > 0.5 ? paint * mix(0.25, 1.0, colour.a) : mix(scene, paint, colour.a);
        edge = rim(zf) * (Drawn > 0.5 ? colour.a : 1.0);
    }
    else if (zb < FAR && dot(across, across) > 0.0) {
        n = normalize(across);
        n = dot(n, back.xyz) > 0.0 ? -n : n;
    }
    float stop = min(zf, zb);
    vec4 a = air(uv, stop);
    if (stop < FAR && !lit) {
        vec3 to = Wound.xyz - p;
        float d2 = dot(to, to);
        float square = (dot(n, normalize(to)) + 0.18) / 1.18;
        // softer than the square: the whole of him shines, not a point
        float fall = 1.0 / (d2 * mix(1.0, 0.4, smoothstep(0.3, 3.0, d2)) + 0.06) * smoothstep(81.0, 16.0, d2);
        float amount = Wound.w * 0.62 * fall * max(square, 0.0) * mix(0.12, 1.0, a.a) * (1.0 + (seen ? 1.1 * Reflex : 0.4) * bright);
        // the nearest skin does not burn out white
        amount = amount / (1.0 + amount * 0.7);
        result += paint * mix(GOLD, IVORY, 0.45) * amount;
        // the rim catches it where the edge looks toward the light, not all round like a line drawn about him
        float toward = smoothstep(-0.25, 0.75, dot(normalize(to), n));
        result += mix(paint, vec3(0.5), 0.35) * mix(GOLD, IVORY, 0.7) * edge * toward * mix(0.3, 1.0, a.a) * Wound.w * 0.5 / (d2 * 1.6 + 0.4);
        if (Flame > 0.0) {
            // what stands in the flame has its light on all sides, most where it turns away
            float round_ = max(nearBody(p, User), nearBody(p, Stand));
            float turned = pow(1.0 - abs(dot(n, normalize(p))), 2.0);
            vec3 burns = mix(mix(GOLD, IVORY, 0.45), COLD, Cold) * Flame;
            result += paint * burns * round_ * (0.10 + 0.9 * turned) + mix(paint, burns, 0.5) * burns * edge * 0.34;
            // and what it throws on the ground and the walls
            vec3 up = mix(User, Stand, 0.5) + vec3(0.0, 0.9, 0.0) - p;
            float far2 = dot(up, up);
            result += paint * burns * 0.42 * max(dot(n, normalize(up)), 0.0) / (far2 * 0.6 + 0.8) * smoothstep(60.0, 10.0, far2);
        }
    }
    vec3 q = p - Face.xyz;
    if (seen && Drawn > 0.5 && !lit) {
        // the face that comes out of the shell is not left in the dark
        result += paint * IVORY * Face.w * 0.16 * exp(-dot(q, q) * 9.0) * (0.4 + 0.6 * max(dot(n, -normalize(p)), 0.0));
        result += own;
    }
    if (World == 1) {
        if (!seen) {
            discard;
        }
        fragColor = vec4(pow(clamp(result, 0.0, 1.0), vec3(1.0 / 2.2)), 1.0);
        return;
    }
    result = mix(scene, result, Drawn > 0.5 && seen ? 1.0 : Strength);
    // thin shafts, cut by what drifts in them
    vec3 w = seenAt(Wound.xyz);
    vec2 off = (uv - w.xy) * vec2(FrameSize.x / FrameSize.y, 1.0);
    float turn = atan(off.y, off.x);
    float fine = noise(vec3(turn * 11.0, 2.0, Tick * 0.022)) * noise(vec3(turn * 27.0, 7.0, Tick * 0.03));
    float broken = smoothstep(0.10, 0.42, fine) * (0.6 + 0.6 * noise(vec3(turn * 5.0, length(off) * 7.0 - Tick * 0.05, 4.0)));
    float clear = 1.0 - 0.8 * Face.w * exp(-dot(q, q) * 9.0) * (stop < FAR ? 1.0 : 0.0);
    vec3 light = glow(glowing * (1.0 + 0.15 * Clear * bright)) * 1.05;
    light += a.rgb;
    light += texture(Shafts, uv).rgb * ShaftLight * broken * clear;
    light += (texture(Bloom0, uv).rgb * 0.13 + texture(Bloom1, uv).rgb * 0.10 + texture(Bloom2, uv).rgb * 0.06) * clear;
    vec3 shown = tone(light * Strength);
    float shine = clamp(dot(shown, REC709), 0.0, 1.0);
    result = min(result, 1.0) * (1.0 - 0.3 * shine);
    result = 1.0 - (1.0 - result) * (1.0 - shown);
    // water and glass before it stay over it
    result = mix(scene, result, through(pane(uv), stop));
    result += (dither(gl_FragCoord.xy) - 0.5) / 400.0;
    fragColor = vec4(pow(clamp(result, 0.0, 1.0), vec3(1.0 / 2.2)), 1.0);
}
