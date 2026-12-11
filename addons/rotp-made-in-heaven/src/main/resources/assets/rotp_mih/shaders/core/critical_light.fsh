#version 330 core
// The light over the whole view at the critical crossing (ADDENDUM-62 B.3), drawn over the world and the hand, under the
// HUD: the galaxy's light engulfing everything, rays from its core split like a prism at their edges; and the white of
// the crossing's flash and of the end, which replaces the view. Laid over the image with a screen blend, so whole white
// is white whatever lies under it.

uniform vec2 CorePos;
uniform int CoreSeen;
uniform float Aspect;
uniform float Engulf;
uniform float White;
uniform float Seconds;

in vec2 texCoord;
out vec4 fragColor;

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

float mihNoise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 b = ivec2(i) + 65536;
    float a = float(hash3(uvec3(uvec2(b), 83u)).x);
    float c = float(hash3(uvec3(uvec2(b + ivec2(1, 0)), 83u)).x);
    float d = float(hash3(uvec3(uvec2(b + ivec2(0, 1)), 83u)).x);
    float e = float(hash3(uvec3(uvec2(b + ivec2(1, 1)), 83u)).x);
    return mix(mix(a, c, f.x), mix(d, e, f.x), f.y) * (1.0 / 4294967296.0);
}

void main() {
    vec2 aspect = vec2(Aspect, 1.0);
    vec3 light = vec3(0.0);
    if (Engulf > 0.0) {
        float e2 = Engulf * Engulf;
        vec2 core = CoreSeen != 0 ? CorePos : vec2(0.5, -0.4);
        vec2 v = (texCoord - core) * aspect;
        float dist = length(v);
        vec2 around = v / max(dist, 1.0e-4);
        vec2 drift = vec2(Seconds * 0.11, -Seconds * 0.07);
        vec3 rays = vec3(mihNoise2(around * 21.0 + drift), mihNoise2(around * 21.7 + drift), mihNoise2(around * 22.6 + drift));
        float reach = exp(-dist / (0.35 + 1.4 * Engulf));
        light += pow(rays, vec3(3.0)) * reach * e2 * 2.4;
        light += vec3(1.0, 0.95, 0.86) * e2 * exp(-dist / (0.08 + 0.5 * Engulf)) * 1.6;
    }
    light = 1.0 - exp(-light);
    light = mix(light, vec3(1.0), clamp(White, 0.0, 1.0));
    fragColor = vec4(light, 1.0);
}
