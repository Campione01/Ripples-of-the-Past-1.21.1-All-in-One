// What the glass behind a sword and the steel before it have in common. Places are texels of an item's picture of 16 by 16, from its
// lower left corner, or of a plane laid through another sword; "along" runs from guard to point and "across" out of the back, both
// counted as on the game's iron sword.
uniform sampler2D Keen;     // how much sword there is round a place, its steps melted: within 0.42, 1.55, 1.15 and 1.5 texels
uniform sampler2D Near;     // the same with its steps, within 1 and 0.45 texels
uniform vec4 Sheet;         // where these two begin, and how far they reach
uniform vec2 Along;
uniform vec2 Across;
uniform vec2 Middle;        // of the picture, on the line through the middle of the blade
uniform vec2 AsIron;        // from the way along this sword to the way along the iron one: what is added, after what is multiplied
uniform float Wider;        // than the iron one, to the back
uniform float Until;        // along: beyond it the steel is not there or not whole
uniform vec2 Shift;         // from the sword to the glass
uniform float Seconds;
uniform float Eye;          // 0 while nobody is wanted, 1 while somebody is

uniform float OverPicture;  // 1 over a shader pack's finished picture
uniform sampler2D Depth;    // of that picture: raw window depth, 1 for the sky
uniform vec2 DepthFilled;   // the part of it an upscaler has filled

flat in vec3 placeLight;    // of the game's light map
flat in float shown;        // 0 in the fog, and less than 1 for a sword that is seen through

float hash(vec3 p) {
    p = fract(p * vec3(.1031, .1030, .0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * f * (f * (f * 6. - 15.) + 10.);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
            mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y),
            f.z);
}

float fbm(vec3 p) {
    return .53 * noise(p) + .29 * noise(p * 2.03 + 7.1) + .18 * noise(p * 4.1 + 3.7);
}

vec4 keen(vec2 p) {
    return texture(Keen, (p - Sheet.xy) / Sheet.zw);
}

vec2 near(vec2 p) {
    return texture(Near, (p - Sheet.xy) / Sheet.zw).rg;
}

float along(vec2 p) {
    return dot(p - Middle, Along) * AsIron.y + AsIron.x;
}

float across(vec2 p) {
    return dot(p - Middle, Across) - Wider;
}

float blade(float s, float c) {
    return (1. - smoothstep(2.1, 2.7, c) * (1. - smoothstep(.2, 1.6, s))) * (1. - smoothstep(Until - .5, Until + .5, s));
}

// the slow draught from the guard to the tip
vec2 stir(vec3 p, out float a) {
    float s = along(p.xy), c = across(p.xy);
    a = fbm(vec3(s * .24 - Seconds * .34, c * .42, p.z * .35 + Seconds * .07));
    float b = fbm(vec3(s * .52 - Seconds * .55, c * .80 + 3.1, p.z * .5 + a * 1.6));
    return vec2(a - .5, b - .5);
}

float night() {
    return clamp((1. - dot(placeLight, vec3(.30, .59, .11))) / .73, 0., 1.);
}

bool isBehindPicture() {
    return OverPicture > .5 && gl_FragCoord.z > texelFetch(Depth, ivec2(gl_FragCoord.xy * DepthFilled), 0).r;
}
