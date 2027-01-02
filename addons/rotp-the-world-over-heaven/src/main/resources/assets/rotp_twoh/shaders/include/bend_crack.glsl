// The crack of a first mark (MarkPaths, MarkShow.reach and opened).

uniform sampler2D uPaths;            // MarkPaths.Sheet
uniform float uParts;
uniform float uReach;
uniform float uOpened;
uniform float uShade;                // MarkPaths.SHADE
uniform float uSheetWidth;           // MarkPaths.SHEET_WIDTH_RADIANS

const float CRACK_PI = 3.14159265358979323846;
const float CRACK_LIMIT = 8.0;       // MarkPaths.Sheet
const int CRACK_FIRST_POINT = 4;
const int CRACK_GAPES = 32;
const vec3 CRACK = vec3(5.0, 3.0, 8.0) / 255.0;

vec2 path(int row, int column) {
    vec4 bytes = floor(texelFetch(uPaths, ivec2(column, row), 0) * 255.0 + 0.5);
    return (vec2(bytes.r * 256.0 + bytes.g, bytes.b * 256.0 + bytes.a) / 65535.0 * 2.0 - 1.0) * CRACK_LIMIT;
}

float asideAt(int row, int points, float along) {
    vec2 before = path(row, CRACK_FIRST_POINT);
    for (int k = 1; k < points; k++) {
        vec2 next = path(row, CRACK_FIRST_POINT + k);
        if (along < next.x) {
            return mix(before.y, next.y, (along - before.x) / (next.x - before.x));
        }
        before = next;
    }
    return before.y;
}

// How much of the crack there is at a place "along" blocks from the point struck, "across" from the blow's axis and "angle" round
// that: itself, and the shade beside it. "soft": half the width of its soft edge, in blocks. As MarkPaths.light.
vec2 crackAt(float along, float across, float angle, float soft) {
    float dark = 0.0;
    float shade = 0.0;
    for (int part = 0; part < int(uParts + 0.5); part++) {
        int row = 2 * part;
        vec2 begins = path(row, 0);
        vec2 goes = path(row, 1);
        vec2 host = path(row, 2);
        float at = along - begins.y;
        float end = goes.x * uReach;
        float turn = angle - begins.x;
        turn -= 2.0 * CRACK_PI * floor(turn / (2.0 * CRACK_PI) + 0.5);
        float beside = across * sin(turn);
        if (at < 0.0 || at >= end || begins.y > host.x * uReach || abs(turn) >= uSheetWidth || abs(beside) > host.y + 0.06) {
            continue;
        }
        float off = abs(beside - asideAt(row, int(path(row, 3).x * CRACK_LIMIT + 0.5), at));
        float taper = 1.0 - at / end;
        float gapeAt = at / goes.x * float(CRACK_GAPES - 1);
        float gape = mix(path(row + 1, int(gapeAt)).x, path(row + 1, min(int(gapeAt) + 1, CRACK_GAPES - 1)).x, fract(gapeAt));
        float halfWidth = (0.0016 + 0.0056 * goes.y * pow(taper, 0.8) * gape) * (0.45 + 0.55 * uOpened);
        dark = max(dark, (1.0 - smoothstep(halfWidth - soft, halfWidth + soft, off)) * min(taper * 10.0, 1.0));
        float near = off / (halfWidth * 2.0 + 0.005);
        shade = max(shade, exp(-near * near) * sqrt(taper));
    }
    return vec2(dark, uShade * shade) * min(uOpened * 1.5, 1.0);
}

// A surface's colour with the crack on it.
vec3 cracked(vec3 colour, float along, float across, float angle, float soft) {
    vec2 crack = crackAt(along, across, angle, soft);
    // never lighter than what it runs over, a black body in the night
    return mix(colour * (1.0 - crack.y), min(CRACK, colour), crack.x);
}
