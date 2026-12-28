#version 330 core

// The second blade behind a sword that is not the spirit's own: volcanic glass, black where it is thick, with the light of the place
// coming through the ground edge, and threads of it that come loose toward the point. Premultiplied; nothing of it has light of its own.
#include "blade_glass_field.glsl"

uniform vec3 Camera;     // in texels of the sword, from the middle of the steel
uniform vec3 ToSun;      // or to the moon
uniform vec3 Up;
uniform float Direct;    // how much of the sun itself gets here
uniform float IsVeil;    // 1 for a slice of what comes loose, 0 for the glass
uniform float Gap;       // from slice to slice

in vec3 at;

out vec4 fragColor;

// x: how thick the glass is, y: how much of it is there, both 0 to 1 and without what hides it
vec2 glass(vec2 place) {
    float a;
    vec2 w = stir(vec3(place, 0.), a);
    vec2 q = place - Shift;
    float s = along(q), c = across(q);
    float tip = smoothstep(2., 8.5, s), low = smoothstep(-3.9, -2.3, s);
    float shape = smoothstep(.40, .56, keen(q - Across * w.y * .30 * tip).x) * blade(s, c);
    float inside = mix(1., smoothstep(.40, .97, keen(q).y), smoothstep(-1.2, .2, c));
    float gone = smoothstep(5.2, 9.4, s + 2.2 * (a - .5) + .5 * c) * .85;
    return vec2(inside, shape * low * (1. - gone));
}

float veil(vec3 p) {
    vec2 q = p.xy - Shift;
    float s = along(q), c = across(q), tip = smoothstep(3., 9., s), low = smoothstep(-4.6, -2.6, s);
    float share = low * smoothstep(.2, 1.4, c + .9 * tip) * (.03 + .24 * Eye);
    if (share <= 0.) return 0.;
    float a;
    vec2 w = stir(p, a);
    vec4 melted = keen(q - Across * (.30 + .75 * Eye + 1.3 * w.y) - Along * (1.2 * w.x + .4 + .7 * Eye));
    float reach = smoothstep(.30, .80, mix(melted.z, melted.w, Eye) * blade(s, c - .8));
    if (reach <= 0.) return 0.;
    float thread = fbm(vec3(s * .17 - Seconds * .50, c * 1.25 + w.x * 2.2, p.z * .9 + Seconds * .12));
    return reach * smoothstep(.44, .66, thread + .10 * tip) * share;
}

void main() {
    if (isBehindPicture()) discard;
    float free_ = 1. - .97 * smoothstep(.30, .70, near(at.xy).y);  // it hangs behind the steel
    vec3 sky = vec3(.60, .72, .98) * pow(placeLight, vec3(1.5));
    vec3 sun = vec3(1., .90, .72) * pow(placeLight, vec3(1.25));
    vec3 dim = min(vec3(1.), placeLight * 4.);
    if (IsVeil > .5) {
        float d = veil(at) * exp(-at.z * at.z * .8) * free_;
        if (d < .002) discard;
        float lit = clamp((d - veil(at + ToSun * .9) * free_) * 4., 0., 1.), k = 1. - exp(-d * 1.6 * Gap);
        fragColor = vec4((vec3(.020, .018, .026) * dim + sky * .035 + sun * lit * .15) * k, k) * shown;
        return;
    }
    vec2 d = glass(at.xy);
    d.y *= free_;
    if (d.y < .004) discard;
    vec3 v = normalize(Camera - at);
    vec2 q = at.xy - Shift;
    float s = along(q), c = across(q);
    // broken like flint: small hollow faces, each turned a little its own way
    vec2 m = vec2(s * .30 + .7 * noise(vec3(q * .40, 2.)), c * .62 + .5 * noise(vec3(q * .45, 6.)));
    vec2 cell = floor(m), in_ = fract(m) - .5;
    float f = hash(vec3(cell, 3.)) - .5, g = hash(vec3(cell, 8.)) - .5;
    float slope = near(q + Across * .7).x - near(q - Across * .7).x;
    vec3 n = normalize(vec3(Across * (slope * 1.3 + f * .26 + in_.y * .55) + Along * (g * .26 + in_.x * .22), sign(v.z)));
    vec3 r = reflect(-v, n);
    float up = dot(r, Up);
    float fres = .055 + .95 * pow(1. - clamp(dot(n, v), 0., 1.), 5.);
    // one long sheen down the hollow of the blade, broken where two faces meet; it slides as the hand turns
    float hollow = c - .15 - 1.1 * dot(v, vec3(Across, 0.)) + .30 * f;
    float sheen = exp(-hollow * hollow * 5.5) * (.55 + .45 * smoothstep(-.2, .3, g)) * smoothstep(-4.5, -2., s);
    // what it mirrors: dark ground, a bright line of horizon, the sky above it, and the sun in one spot
    vec3 seen = mix(vec3(.10, .13, .06) * pow(placeLight, vec3(1.1)), mix(sky * 1.25, sky * .75, smoothstep(.0, .8, up)),
            smoothstep(-.05, .06, up)) + sun * pow(max(dot(r, ToSun), 0.), 60.) * 9. * Direct;
    // light that has come through: only in the last ground texel, honey at the very edge, then deep, then none
    float thick = d.x;
    vec3 through = exp(-thick * vec3(4.3, 6.4, 13.));
    float behind = .45 + .55 * pow(clamp(dot(-v, ToSun) * .5 + .5, 0., 1.), 1.5);
    float alive = .30 + .70 * smoothstep(.30, .70, noise(vec3(s * .42 - Seconds * .25, 1., 4.)));
    vec3 amber = (sun * 1.25 + sky * .10) * through * vec3(1., .80, .38) * behind * alive * (.38 + .92 * Eye) * smoothstep(-3.4, -1.2, s);
    // the edge itself is a hair of light: the ground bevel looks at the sky, and at the sun where the look agrees
    float edge = keen(q).x;
    float hair = smoothstep(.42, .54, edge) * smoothstep(.86, .60, edge) * smoothstep(.1, .9, c);
    float turn = pow(.5 + .5 * cos(6.2831 * (s * .062 + dot(v, vec3(Along, 0.)) * 1.2 - Seconds * .07)), 7.);
    vec3 line = (sky * .16 + sun * vec3(1., .86, .58) * turn) * hair * (.35 + .65 * alive) * (.35 + .65 * Eye)
            * smoothstep(-3.4, -1.2, s) * mix(1., 3.2, night());
    float k = d.y * mix(.40, .97, smoothstep(.02, .42, thick));
    vec3 shine = mix(sky, sun, .45) * sheen * (.10 + .10 * Eye) * smoothstep(.35, .8, thick);
    fragColor = vec4((vec3(.006, .006, .010) * dim + seen * fres * (.9 + .5 * Eye) + shine) * k + (amber + line) * d.y, k) * shown;
}
