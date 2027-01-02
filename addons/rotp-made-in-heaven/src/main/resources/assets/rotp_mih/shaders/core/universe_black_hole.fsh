#version 330 core
// The universe's end (DESIGN B.1 S2-S3): a black hole forming where the sky was, with its shadow, the photon ring, an
// accretion disk seen nearly edge on, the far side of the disk lensed over the shadow, and the stars behind bent around
// it. Drawn as the sky without shaders, and over a shader pack's final image where the void shell shows.

uniform sampler2D Sampler0;
uniform mat4 InvViewProj;
uniform float PixelAngle;
uniform vec2 MaskSize;
uniform int UseMask;
uniform int MarkerA;
uniform int MarkerB;
uniform vec3 HoleDir;
uniform float Hole;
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

// One layer of stars: at most one per cell of a 3D grid, kept only near the unit sphere, so there is no seam and no
// pole; a layer too fine for the pixel fades out.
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
        vec3 tint = r2.z < 0.6
                ? mix(vec3(1.0, 0.72, 0.50), vec3(1.0, 0.95, 0.88), r2.z / 0.6)
                : mix(vec3(1.0, 0.95, 0.88), vec3(0.70, 0.82, 1.0), (r2.z - 0.6) / 0.4);
        sum += tint * magnitude * exp(-q);
    }
    return sum * fade;
}

vec3 stars(vec3 d) {
    return starLayer(d, 17.0, 11.0, 0.60, 0.020) + starLayer(d, 37.0, 29.0, 0.70, 0.014)
            + starLayer(d, 79.0, 61.0, 0.70, 0.009);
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
    float shadow = 0.16 * Hole + 1.0e-4;

    // The light behind comes from farther out than it looks: the background is read pushed away from the hole.
    vec3 seen = d;
    vec3 axis = cross(h, d);
    float axisLength = length(axis);
    if (axisLength > 1.0e-5) {
        axis /= axisLength;
        float bend = min(shadow * shadow * 2.2 / max(theta, 1.0e-3), 1.2);
        seen = d * cos(bend) + cross(axis, d) * sin(bend) + axis * dot(axis, d) * (1.0 - cos(bend));
    }
    vec3 color = vec3(0.0008, 0.0006, 0.0016) + stars(seen);

    // The disk in the hole's own frame, nearly edge on.
    vec3 up = abs(h.y) < 0.95 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    vec3 ex = normalize(cross(up, h));
    vec3 ey = cross(h, ex);
    vec2 p = vec2(dot(d, ex), dot(d, ey));
    vec2 q = vec2(p.x, p.y / 0.32);
    float r = length(q);
    float phi = atan(q.y, q.x);
    float inner = shadow * 2.2;
    float outer = shadow * 6.0;
    float band = smoothstep(inner, inner * 1.15, r) * (1.0 - smoothstep(outer * 0.6, outer, r));
    float swirl = 0.5 + 0.5 * sin(phi * 3.0 - Seconds * 2.0 / max(r / shadow, 1.0) + log(max(r / shadow, 1.0e-3)) * 6.0);
    float doppler = 1.0 + 0.7 * cos(phi);
    float heat = saturate(1.0 - (r - inner) / max(outer - inner, 1.0e-4));
    vec3 diskColor = mix(vec3(1.0, 0.35, 0.08), vec3(1.0, 0.90, 0.75), heat * heat);
    float disk = band * (0.55 + 0.45 * swirl) * doppler * Hole;

    bool inShadow = theta < shadow;
    if (inShadow) color = vec3(0.0);
    // the near half of the disk passes in front of the shadow, the far half is seen lensed over it
    float nearSide = inShadow ? step(p.y, 0.0) : 1.0;
    color += diskColor * disk * nearSide * 2.0;
    float arc = exp(-pow((theta - shadow * 1.35) / (shadow * 0.18), 2.0))
            * smoothstep(-0.2, 0.6, normalize(p + vec2(1.0e-6)).y);
    color += vec3(1.0, 0.75, 0.45) * arc * Hole * 1.5 * (inShadow ? 0.0 : 1.0);
    float photon = exp(-pow((theta - shadow * 1.05) / max(shadow * 0.04, PixelAngle * 1.5), 2.0));
    color += vec3(1.0, 0.92, 0.80) * photon * Hole * 2.5;
    // the matter falling in: a faint violet glow drawn towards the hole
    color += vec3(0.05, 0.02, 0.08) * Hole * exp(-theta * 2.5);

    color = 1.0 - exp(-color * 1.4);
    fragColor = beside.a > 0.0 ? vec4(mix(beside.rgb, color, cover), 1.0) : vec4(color, cover);
}
