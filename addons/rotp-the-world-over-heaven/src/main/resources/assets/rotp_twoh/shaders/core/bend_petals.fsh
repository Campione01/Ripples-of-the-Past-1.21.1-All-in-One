#version 150

// Reality rewritten on a body, and a body erased (PetalShow, PetalFx): its own colours are drawn long to its middle and turn
// there, in petals, the more the nearer; nothing at its outline. For an erase the outline itself is then drawn to that middle,
// some petals sooner than others, and closes. The body is a layer of its own (BodyLayer): what stands behind it, before it or
// carries it is another picture and is never touched. Lengths in blocks on the plane through the middle that faces the eye.

uniform sampler2D uLayer;            // BodyLayer: colour, and whether the body is there
uniform sampler2D uLies;             // how many blocks ahead it is, 0 where it is not; which side of a pixel front, 0 for no front
uniform sampler2D uSceneDepthTex;
uniform vec2 uDepthRange;            // EntityMaskCompositeContext.Sources
uniform vec2 uHidden;                // so much nearer than the body, in blocks, is what hides it, and more for each block it is away
uniform float uDepthWriteAlpha;      // from so much of it on it is in the picture's depth

uniform vec2 uMiddle;                // on the screen, in pixels
uniform float uBlockPixels;          // a block there
uniform vec2 uLayerMiddle;           // in the layer, in its pixels
uniform float uLayerBlockPixels;
uniform vec2 uLayerUsed;             // so many of its pixels are in use, from the lower left corner
uniform float uFartherBlocks;        // so much farther ahead than uLies says is the body now: whoever looks has moved since
uniform vec2 uExtent;                // how far the body goes to each side of its middle, across and up
uniform float uSize;                 // MarkShow.bodySize
uniform float uTurned;               // PetalShow, 0 to 1
uniform float uClosed;
uniform float uSeed;

in vec2 vUv;
out vec4 fragColor;

const float PI = 3.14159265358979323846;
const float TURN = 240.0 * PI / 180.0;
const float OUTLINE_TURN = 130.0 * PI / 180.0;
const float DRAWN_IN = 1.0;
const float PETALS = 6.0;
const float BLUR = 0.22;             // of the way, more towards the end
const int MOST_TAPS = 13;
const float TAP_PIXELS = 2.0;

float blocksAhead(float depth) {
    return uDepthRange.x / ((1.0 - depth) + depth * uDepthRange.y);
}

float depthOf(float ahead) {
    return (1.0 - uDepthRange.x / ahead) / (1.0 - uDepthRange.y);
}

vec2 inLayer(vec2 p) {
    return uLayerMiddle + p * uLayerBlockPixels;
}

// Beyond the part in use the textures are empty: what comes from there has the colour of that part's edge.
vec4 layerAt(vec2 p) {
    vec2 at = inLayer(p);
    vec4 colour = textureLod(uLayer, clamp(at, vec2(0.5), uLayerUsed - 0.5) / vec2(textureSize(uLayer, 0)), 0.0);
    return any(lessThan(at, vec2(0.0))) || any(greaterThan(at, uLayerUsed)) ? vec4(colour.rgb, 0.0) : colour;
}

vec2 liesAt(vec2 p) {
    return texelFetch(uLies, ivec2(clamp(inLayer(p), vec2(0.0), uLayerUsed - 1.0)), 0).xy;
}

// Where of the whole body the place p of the closing one is.
vec2 opened(vec2 p, float way, float closed) {
    float r = length(p);
    float angle = atan(p.y, p.x) - OUTLINE_TURN * closed * way * exp(-pow(r / (0.55 * uSize), 2.0));
    float petal = 0.5 + 0.5 * cos(PETALS * angle + 1.1 * sin(angle + uSeed) + 0.7 * sin(2.0 * angle - uSeed));
    r /= max((1.0 - closed) * (1.0 - 0.62 * closed * petal), 1.0e-3);
    r *= 1.0 + 0.5 * DRAWN_IN * closed * exp(-pow(r / (0.28 * uSize), 2.0));
    return r * vec2(cos(angle), sin(angle));
}

// Where the colour that is at the place q of the whole body now came from, in the body's own measure, so that a tall one is not
// cut by a circle. At the very heart it is calm again: nothing could be told there but crumbs.
vec2 source(vec2 q, float way) {
    vec2 unit = q / uExtent;
    float rho = max(length(unit), 1.0e-4);
    float angle = atan(q.y, q.x);
    float left = clamp(1.0 - rho, 0.0, 1.0);
    float fold = cos(PETALS * angle + 1.3 * sin(angle + uSeed) + 0.9 * sin(2.0 * angle - uSeed) + 1.6 * rho);
    float power = 1.0 - DRAWN_IN * 0.55 * uTurned * way * smoothstep(0.0, 0.55, left) * (1.0 + 0.26 * fold);
    unit *= pow(max(rho, 0.05), clamp(power, 0.2, 1.0) - 1.0);
    float turn = -TURN * uTurned * way * left * left * (1.0 + 0.16 * fold);
    float c = cos(turn);
    float s = sin(turn);
    return vec2(c * unit.x - s * unit.y, s * unit.x + c * unit.y) * uExtent;
}

void main() {
    vec2 p = (gl_FragCoord.xy - uMiddle) / uBlockPixels;
    float blur = BLUR * (0.5 + 1.6 * uClosed);
    vec2 wholes[2];
    vec2 sources[2];
    for (int end = 0; end < 2; end++) {
        float off = float(end) - 0.5;
        wholes[end] = opened(p, 1.0 + off * blur, min(uClosed * (1.0 + 0.10 * off), 0.995));
        sources[end] = source(wholes[end], 1.0 + off * blur);
    }
    float smear = max(distance(wholes[0], wholes[1]), distance(sources[0], sources[1])) * uLayerBlockPixels;
    // where the smear is long the picture is read at places nearer to each other than two of its pixels, as far as that goes
    int taps = clamp(int(ceil(smear / TAP_PIXELS)), 1, MOST_TAPS);

    vec3 sum = vec3(0.0);
    float cover = 0.0;
    float lies = 0.0;
    for (int k = 0; k < taps; k++) {
        float off = taps == 1 ? 0.0 : float(k) / float(taps - 1) - 0.5;
        float way = 1.0 + off * blur;
        vec2 whole = opened(p, way, min(uClosed * (1.0 + 0.10 * off), 0.995));
        float there = layerAt(whole).a;
        if (there <= 0.0) {
            continue;
        }
        vec2 here = liesAt(whole);
        vec2 from = source(whole, way);
        // a pixel front's own cells, and the block on its other side, are not drawn into this one
        if (here.y != 0.0 && liesAt(from).y != here.y) {
            from = whole;
        }
        sum += layerAt(from).rgb * there;
        cover += there;
        if (here.x > 0.0) {
            lies = max(lies, here.x + uFartherBlocks);
        }
    }
    if (cover <= 0.0) {
        discard;
    }
    float scene = texelFetch(uSceneDepthTex, ivec2(gl_FragCoord.xy), 0).r;
    if (lies > 0.0 && lies - blocksAhead(scene) > uHidden.x + uHidden.y * lies) {
        discard;
    }
    // thin glass as it closes: what is behind shows through a little
    float alpha = cover / float(taps) * (1.0 - 0.35 * uClosed);
    fragColor = vec4(sum / cover, alpha);
    // uLies is rounded: a body that stands must not come to lie behind its own unbent picture
    gl_FragDepth = lies > 0.0 && alpha >= uDepthWriteAlpha ? min(depthOf(lies), scene) : 1.0;
}
