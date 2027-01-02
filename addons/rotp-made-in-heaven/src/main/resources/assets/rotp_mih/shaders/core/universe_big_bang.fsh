#version 330 core
// The universe's birth (DESIGN B.1 S4): from the point the void collapsed to, a fireball expands until it fills the
// sky, cooling from blue-white through yellow and orange to a dull red, and the first stars come out as it fades.

uniform sampler2D Sampler0;
uniform mat4 InvViewProj;
uniform float PixelAngle;
uniform vec2 MaskSize;
uniform int UseMask;
uniform int MarkerA;
uniform int MarkerB;
uniform vec3 HoleDir;
uniform float Bang;
uniform float Seconds;

in vec2 texCoord;
out vec4 fragColor;

#define saturate(x) clamp(x, 0.0, 1.0)

bool isMarked(float depth) {
    uint bits = floatBitsToUint(depth);
    return bits == uint(MarkerA) || bits == uint(MarkerB);
}

#moj_import <jojo_ripples:cosmos_edge.glsl>

uvec3 hash3(uvec3 v) {
    v = v * 1664525u + 1013904223u;
    v.x += v.y * v.z;
    v.y += v.z * v.x;
    v.z += v.x * v.y;
    v ^= v >> 16u;
    v.x += v.y * v.z;
    v.y += v.z * v.x;
    v.z += v.x * v.y;
    return v;
}

float noise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    float sum = 0.0;
    for (int k = 0; k < 8; k++) {
        vec3 corner = vec3(k & 1, (k >> 1) & 1, (k >> 2) & 1);
        float value = float(hash3(uvec3(ivec3(i + corner) + 65536)).x) * (1.0 / 4294967296.0);
        vec3 w = mix(1.0 - f, f, corner);
        sum += value * w.x * w.y * w.z;
    }
    return sum;
}

vec3 blackbody(float kelvin) {
    float t = kelvin / 100.0;
    float red = t <= 66.0 ? 255.0 : 329.698727446 * pow(t - 60.0, -0.1332047592);
    float green = t <= 66.0 ? 99.4708025861 * log(t) - 161.1195681661 : 288.1221695283 * pow(t - 60.0, -0.0755148492);
    float blue = t >= 66.0 ? 255.0 : (t <= 19.0 ? 0.0 : 138.5177312231 * log(t - 10.0) - 305.0447927307);
    vec3 rgb = clamp(vec3(red, green, blue), 0.0, 255.0) / 255.0;
    return rgb / max(max(rgb.r, rgb.g), max(rgb.b, 1.0e-3));
}

vec3 starLayer(vec3 d, float cells, float seed, float fill, float gain) {
    float sigmaCells = max(PixelAngle * 0.75, 0.0006) * cells;
    float fade = saturate((0.17 - sigmaCells) * 25.0);
    if (fade <= 0.0) return vec3(0.0);
    float inv = 0.5 / (sigmaCells * sigmaCells);
    vec3 g = d * cells;
    ivec3 base = ivec3(floor(g - 0.5));
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        ivec3 cell = base + ivec3(i & 1, (i >> 1) & 1, (i >> 2) & 1);
        uvec3 h = hash3(uvec3(cell + 32768) + uvec3(uint(seed)));
        vec3 r = vec3(h) * (1.0 / 4294967296.0);
        vec3 star = vec3(cell) + 0.2 + r * 0.6;
        float len = length(star);
        if (abs(len - cells) > 0.2) continue;
        vec3 off = star * (cells / len) - g;
        float q = dot(off, off) * inv;
        if (q > 7.0) continue;
        vec3 r2 = vec3(hash3(h + 7u)) * (1.0 / 4294967296.0);
        if (r2.x > fill) continue;
        float magnitude = gain * min(pow(max(r2.y, 1.0e-3), -0.9), 50.0);
        sum += blackbody(mix(3200.0, 12000.0, r2.z * r2.z)) * magnitude * exp(-q);
    }
    return sum * fade;
}

void main() {
    float cover = voidCoverage(texCoord);
    vec4 beside = withoutTheWall(texCoord, cover);
    if (cover <= 0.0) {
        if (beside.a <= 0.0) discard;
        fragColor = beside;
        return;
    }
    vec4 far = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    vec3 h = normalize(HoleDir);
    float theta = acos(clamp(dot(d, h), -1.0, 1.0));
    float bang = saturate(Bang);
    float left = 1.0 - bang;

    // the fireball's angular radius: from a point to the whole sky
    float radius = mix(0.02, 3.3, pow(bang, 0.55));
    float inside = 1.0 - smoothstep(radius * 0.75, radius, theta);
    float rim = exp(-pow((theta - radius) / max(0.05 * radius, PixelAngle * 2.0), 2.0)) * left;
    float grain = noise(d * 7.0 + vec3(Seconds * 0.35)) * 0.6 + noise(d * 19.0 - vec3(Seconds * 0.5)) * 0.4;
    vec3 tint = blackbody(mix(30000.0, 1500.0, pow(bang, 0.7)));
    float bright = left * left * 6.0 + 0.15 * left;
    vec3 color = tint * (inside * bright * (0.8 + 0.4 * grain) + rim * 2.0);
    // the cooled universe's afterglow, and the first stars
    color += vec3(0.010, 0.004, 0.003) * bang;
    color += (starLayer(d, 19.0, 101.0, 0.55, 0.018) + starLayer(d, 43.0, 131.0, 0.65, 0.012)) * smoothstep(0.55, 1.0, bang);

    color = 1.0 - exp(-color);
    fragColor = beside.a > 0.0 ? vec4(mix(beside.rgb, color, cover), 1.0) : vec4(color, cover);
}
