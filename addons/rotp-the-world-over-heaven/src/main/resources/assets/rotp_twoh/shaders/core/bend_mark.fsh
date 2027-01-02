#version 150

#moj_import <rotp_twoh:bend_crack.glsl>
#moj_import <rotp_twoh:bend_noise.glsl>

// The show of a first mark (MarkShow, MarkFx), drawn anew out of the picture so far: the body's own visible pixels take their
// colours from where bend_shift.fsh says they came from, and the crack lies over them on the body's surface. What stands
// before the body, a fist above all, is neither bent nor taken; beside it only the air right at its outline trembles. Colours
// are those of the screen. Places are camera-relative; pixels are the mask's.

uniform sampler2D uEntityDepthTex;   // of the target alone, 1 where it is not
uniform sampler2D uSceneDepthTex;
uniform sampler2D uSceneColorTex;    // EntityMaskCompositeContext.copyScene
uniform sampler2D uShift;            // bend_shift.fsh's two pictures
uniform sampler2D uAir;
uniform vec2 uDepthRange;            // EntityMaskCompositeContext.Sources
uniform vec2 uHidden;                // so much nearer than the body, in blocks, is what hides it, and more for each block it is away

uniform vec2 uField;                 // BendField.Field: its texels, the first pixel, a texel's pixels and blocks
uniform vec2 uFirst;
uniform float uTexelPixels;
uniform float uTexelBlocks;

uniform vec3 uEye;                   // from here the view opens; one block ahead lies at uEye + uAhead + x uAcross + y uUpwards
uniform vec3 uAhead;
uniform vec3 uAcross;
uniform vec3 uUpwards;
uniform vec3 uStruck;                // the point struck
uniform vec3 uBlow;                  // into the surface there
uniform vec3 uStruckAt;              // the same point on the screen, in pixels, and how far ahead it is
uniform float uBlockPixels;          // a block there
uniform vec2 uFist;                  // from there towards the fist, on the screen, of length 1
uniform float uSize;                 // MarkShow.bodySize
uniform float uSpark;                // MarkShow.spark, and which arcs of MarkPaths
uniform float uArcTick;
uniform float uArcs;
uniform float uInk;                  // MarkShow.ink
uniform float uSeconds;
uniform float uSeed;

in vec2 vUv;
out vec4 fragColor;

const int MOST_TAPS = 13;
const float TAP_PIXELS = 1.5;        // farther from each other they would show a line of the skin as many
const float EDGE_TEXELS = 2.0;       // of the field: so near to the outline it does not tell which pixels are the body's
const float BESIDE_BLOCKS = 0.12;    // beside the outline: what is so much nearer than the body stands before it
const float FIST_DEEP_BLOCKS = 0.6;  // what lies so near to the point struck may be the fist
const float FIST_BLOCKS = 0.24;      // from the point struck to the middle of the fist, on the screen, and half its width
const float FIST_HALF_BLOCKS = 0.125;
const vec3 INK = vec3(18.0, 10.0, 44.0) / 255.0;
const float INK_LIT_FROM = 0.14;     // a surface as bright as that, brown fur by day, shows the shred in its own colour

const int ARCS_FROM_ROW = 8;         // MarkPaths.Sheet
const int ARC_POINTS = 8;
const vec3 ARC[2] = vec3[2](vec3(191.0, 230.0, 255.0) / 255.0, vec3(217.0, 204.0, 255.0) / 255.0);
const vec3 ARC_GLOW[2] = vec3[2](vec3(127.0, 184.0, 255.0) / 255.0, vec3(155.0, 134.0, 240.0) / 255.0);

ivec2 onScreen(vec2 at) {
    return clamp(ivec2(floor(at)), ivec2(0), textureSize(uSceneDepthTex, 0) - 1);
}

float blocksAhead(float depth) {
    return uDepthRange.x / ((1.0 - depth) + depth * uDepthRange.y);
}

bool isSeen(ivec2 px) {
    float own = texelFetch(uEntityDepthTex, px, 0).r;
    if (own >= 1.0) {
        return false;
    }
    float body = blocksAhead(own);
    return body - blocksAhead(texelFetch(uSceneDepthTex, px, 0).r) <= uHidden.x + uHidden.y * body;
}

// At a place of the picture, for a texture of the field's.
vec2 fieldUv(vec2 at) {
    return clamp((at - uFirst) / uTexelPixels, vec2(0.5), uField - 0.5) / vec2(textureSize(uShift, 0));
}

vec4 airAt(vec2 at) {
    return texelFetch(uAir, ivec2(clamp((at - uFirst) / uTexelPixels, vec2(0.0), uField - 1.0)), 0);
}

vec3 pictureAt(vec2 at) {
    return textureLod(uSceneColorTex, at / vec2(textureSize(uSceneColorTex, 0)), 0.0).rgb;
}

// Blocks from the outline, below 0 beside the body.
float insideAt(vec2 at) {
    return textureLod(uAir, fieldUv(at), 0.0).z;
}

// Away from the nearest place of the outline, of length 1; 0 in the middle of a part as thin as that.
vec2 inwards(vec2 at) {
    vec2 off = vec2(uTexelPixels, 0.0);
    vec2 slope = vec2(insideAt(at + off.xy) - insideAt(at - off.xy), insideAt(at + off.yx) - insideAt(at - off.yx));
    float steep = length(slope);
    return steep > 0.1 * uTexelBlocks ? slope / steep : vec2(0.0);
}

// Never a colour from beside the body: near the outline each place is looked at, farther in the field has told already.
bool isBody(vec2 at) {
    return insideAt(at) > EDGE_TEXELS * uTexelBlocks || isSeen(onScreen(at));
}

vec3 bent(vec2 at) {
    vec4 shift = textureLod(uShift, fieldUv(at), 0.0) * uBlockPixels;
    float smear = distance(shift.xy, shift.zw);
    int taps = smear < 1.0 ? 1 : min(int(ceil(smear / TAP_PIXELS)) + 1, MOST_TAPS);
    // What comes from the very edge is taken from a little within it, as far as it has moved at all: along the steps of the
    // edge's pixels every other place would be the body's, and the colour there break up into crumbs.
    float edge = EDGE_TEXELS * uTexelBlocks;
    float within = min(edge, 0.25 * length(shift.xy + shift.zw) / uBlockPixels);
    vec3 sum = vec3(0.0);
    int found = 0;
    for (int k = 0; k < taps; k++) {
        vec2 from = at + mix(shift.xy, shift.zw, taps == 1 ? 0.5 : float(k) / float(taps - 1));
        float inside = insideAt(from);
        if (inside <= edge) {
            if (inside < within && inside > -edge) {
                from += inwards(from) * (within - inside) * uBlockPixels;
            }
            if (!isSeen(onScreen(from))) {
                continue;
            }
        }
        sum += pictureAt(from);
        found++;
    }
    if (found > 0) {
        return sum / float(found);
    }
    // all of them behind the fist or beside the body: from nearer by, or single pixels stand out there in their old colour
    vec2 nearer = at + 0.25 * (shift.xy + shift.zw);
    return pictureAt(isBody(nearer) ? nearer : at);
}

// The body at a place of the picture where it is seen: bent, with the crack.
vec3 body(vec2 at) {
    vec3 colour = bent(at);
    vec2 screen = at / vec2(textureSize(uSceneDepthTex, 0)) * 2.0 - 1.0;
    float ahead = blocksAhead(texelFetch(uEntityDepthTex, onScreen(at), 0).r);
    vec3 from = uEye + (uAhead + screen.x * uAcross + screen.y * uUpwards) * ahead - uStruck;
    float deep = dot(from, uBlow);
    if (uOpened <= 0.01 || deep < -0.12 || deep > 0.75 * uSize) {
        return colour;
    }
    vec3 side = normalize(cross(uBlow, abs(uBlow.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
    vec3 beside = from - deep * uBlow;
    float across = length(beside);
    float angle = atan(dot(beside, cross(side, uBlow)), dot(beside, side));
    return cracked(colour, across + max(deep, 0.0), across, angle, 0.6 / uBlockPixels);
}

// The arcs of this tick at a place of the picture, in blocks from the point struck: their colour over what is there, and how much of it.
vec4 arcs(vec2 p) {
    p = vec2(dot(p, uFist), dot(p, vec2(-uFist.y, uFist.x)));
    float fine = max(0.0026, 0.55 / uBlockPixels);
    vec4 light = vec4(0.0);
    int row = ARCS_FROM_ROW + int(uArcTick + 0.5);
    for (int k = 0; k < int(uArcs + 0.5); k++) {
        float off = 9.0;
        vec2 a = path(row, k * ARC_POINTS);
        for (int corner = 1; corner < ARC_POINTS; corner++) {
            vec2 b = path(row, k * ARC_POINTS + corner);
            vec2 way = b - a;
            off = min(off, distance(p, a + way * clamp(dot(p - a, way) / max(dot(way, way), 1.0e-9), 0.0, 1.0)));
            a = b;
        }
        float glow = 0.30 * exp(-off * off / (0.013 * 0.013)) * uSpark;
        float core = exp(-off * off / (fine * fine)) * uSpark;
        light = vec4(ARC_GLOW[k] * glow, glow) + light * (1.0 - glow);
        light = vec4(ARC[k] * core, core) + light * (1.0 - core);
    }
    return light;
}

// The ragged shred of dark indigo that hangs at the lower edge of the fist, over what is there, at a place as for the arcs. A
// player's own hand is drawn after the level, so the fist is where the blow has it and is not looked for in the depth; only a
// strip along its edge is drawn, so that a fist which is elsewhere leaves no dark patch on the body.
float ink(vec2 p) {
    vec2 fist = uFist * FIST_BLOCKS;
    vec2 off = (p - fist - vec2(-0.05, -0.07)) / vec2(0.13, 0.09);
    float near = exp(-dot(off, off));
    if (near < 0.01) {
        return 0.0;
    }
    float away = distance(p, fist + uFist * max(dot(p - fist, uFist), 0.0)) - FIST_HALF_BLOCKS;
    int seed = int(uSeed + 0.5);
    float ragged = noise(vec2(p.x * 13.0 + 2.1 * uSeconds, p.y * 26.0 + 9.0 * uSeconds), seed)
        + 0.5 * noise(vec2(p.x * 29.0, p.y * 41.0), seed + 1);
    float much = smoothstep(0.05, 0.30, near * (1.0 - smoothstep(0.0, 0.055, away)) + 0.35 * ragged - 0.12) * near;
    return min(much * 1.2, 0.88) * smoothstep(-0.03, 0.0, away) * uInk;
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    vec2 here = vec2(px) + 0.5;
    float scene = texelFetch(uSceneDepthTex, px, 0).r;
    float ahead = blocksAhead(scene);
    vec4 air = airAt(here);
    bool seen = isSeen(px);
    bool before = !seen && (texelFetch(uEntityDepthTex, px, 0).r < 1.0 || ahead < air.w - BESIDE_BLOCKS);

    vec4 light = vec4(0.0);
    if (uSpark > 0.0 && (seen || before && abs(ahead - uStruckAt.z) < FIST_DEEP_BLOCKS)) {
        light = arcs((here - uStruckAt.xy) / uBlockPixels);
    }

    // a hair aside, the outline with it: what hides the body does not tremble; less and less towards the edge of the screen,
    // beyond which there is nothing to take
    vec2 at = here;
    vec2 off = textureLod(uAir, fieldUv(here), 0.0).xy * uBlockPixels;
    vec2 room = min(here, vec2(textureSize(uSceneDepthTex, 0)) - here);
    off *= room / (room + abs(off));
    if (!before && off != vec2(0.0)) {
        vec2 aside = here + off;
        ivec2 there = onScreen(aside);
        if (isSeen(there) || texelFetch(uEntityDepthTex, there, 0).r >= 1.0
                && blocksAhead(texelFetch(uSceneDepthTex, there, 0).r) >= air.w - BESIDE_BLOCKS) {
            at = aside;
        }
    }
    vec4 picture = vec4(0.0);
    if (!before && isSeen(onScreen(at))) {
        picture = vec4(body(at), 1.0);
    } else if (at != here) {
        picture = vec4(pictureAt(at), 1.0);
    }
    if (uInk > 0.0 && seen) {
        float dark = ink((here - uStruckAt.xy) / uBlockPixels);
        // it has no light of its own: on a body that lies in the dark it is as dark
        vec3 shred = INK * min(dot(picture.rgb, vec3(0.30, 0.59, 0.11)) / INK_LIT_FROM, 1.0);
        picture = vec4(shred * dark, dark) + picture * (1.0 - dark);
    }
    picture = light + picture * (1.0 - light.a);
    if (picture.a < 0.004) {
        discard;
    }
    fragColor = vec4(picture.rgb / picture.a, picture.a);
    gl_FragDepth = scene;
}
