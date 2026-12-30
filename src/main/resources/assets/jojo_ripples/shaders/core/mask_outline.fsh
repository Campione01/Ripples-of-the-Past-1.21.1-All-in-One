#version 150

// The steps of OutlineField: which pixel of the mask is nearest to this texel's middle.
// uJump 0, the first step: of the pixels the texel covers. It covers several, and a rod one pixel wide must not fall
// between two texels.
// uJump k: of what the nine texels k apart have found, this one among them. With k = 1 the pixels under the texel found
// are looked at again from here: it has kept the one nearest to itself, which may lie on the far side of the outline.
// uJump -k: as k, without that second look, for a rough field whose reader leaves room for it.

uniform sampler2D uMaskTex;
uniform sampler2D uNearestTex;
uniform vec2 uMaskSize;
uniform vec2 uFieldSize;
// The drawn part of the field in texels, from the first to one past the last: what lies outside is of another body.
uniform vec4 uPart;
uniform float uJump;

out vec4 fragColor;

const float MASK_THRESHOLD = 0.05;

void main() {
    vec2 pixels = uMaskSize / uFieldSize;
    vec2 middle = gl_FragCoord.xy * pixels;
    ivec2 texel = ivec2(gl_FragCoord.xy);
    int jump = int(abs(uJump));
    // A pixel's index + 1; 0 is none.
    vec2 place = vec2(0.0);
    float best = 1.0e12;

    if (jump > 0) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                ivec2 at = texel + ivec2(x, y) * jump;
                if (any(lessThan(at, ivec2(uPart.xy))) || any(greaterThanEqual(at, ivec2(uPart.zw)))) {
                    continue;
                }
                vec2 found = floor(texelFetch(uNearestTex, at, 0).rg * 65535.0 + 0.5);
                if (found.x < 0.5) {
                    continue;
                }
                vec2 away = found - 0.5 - middle;
                float squared = dot(away, away);
                if (squared < best) {
                    best = squared;
                    place = found;
                }
            }
        }
        if (place.x > 0.5) {
            texel = ivec2((place - 0.5) / pixels);
        }
    }

    if (jump == 0 || jump == 1 && uJump > 0.0 && place.x > 0.5) {
        ivec2 first = ivec2(floor(vec2(texel) * pixels));
        ivec2 last = min(ivec2(ceil(vec2(texel + 1) * pixels)), ivec2(uMaskSize)) - 1;
        for (int y = first.y; y <= last.y; y++) {
            for (int x = first.x; x <= last.x; x++) {
                vec4 mask = texelFetch(uMaskTex, ivec2(x, y), 0);
                if (max(mask.a, max(mask.r, max(mask.g, mask.b))) < MASK_THRESHOLD) {
                    continue;
                }
                vec2 away = vec2(x, y) + 0.5 - middle;
                float squared = dot(away, away);
                if (squared < best) {
                    best = squared;
                    place = vec2(x, y) + 1.0;
                }
            }
        }
    }
    fragColor = vec4(place / 65535.0, 0.0, 1.0);
}
