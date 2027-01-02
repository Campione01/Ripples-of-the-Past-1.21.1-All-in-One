#version 150

#moj_import <fog.glsl>

// Life Shot's beam: life_shot.fsh of Gold Experience Requiem 1.2.3 (Inza, GPL-3.0). Ours is that its squares are drawn finer
// where one of them would cover many pixels, that an eye inside the beam sees it, and the depth and fog at the end.
// Lengths in blocks, Age in ticks from the shot.

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float FogStart;
uniform float FogEnd;
uniform vec3 Start;
uniform vec3 Across;
uniform vec3 Up;
uniform vec3 Axis;
uniform vec3 Eye;
uniform float BeamLength;
uniform float BeamRadius;
uniform float Age;
uniform float Seed;
uniform float Dissolve;
uniform float Opacity;
// 1: only the depth of the solid column is wanted, not of the glow and the grains round it.
uniform float SolidOnly;

in vec3 localPos;
in float vertexDistance;

out vec4 fragColor;

const vec3 AMBER = vec3(0.58, 0.20, 0.015);
const vec3 HONEY = vec3(1.00, 0.69, 0.035);
const vec3 GOLD = vec3(1.00, 0.91, 0.29);
const vec3 IVORY = vec3(1.00, 0.99, 0.83);
const float EXTENT_RADII = 2.45;
const float TEXEL_RADII = 0.125;
// A texel that would be larger than this on the screen is halved, and halved once more.
const float TEXEL_PIXELS = 3.2;
const float MOST_HALVINGS = 2.0;
// Amber this much nearer to honey where the squares are finer: close up its darkest squares look like holes.
const float LIFTED = 0.30;
const float DEPTH_NOT_NEARER_THAN = 0.06;
// Where the column has thinned out more than this, water and glass behind it may be drawn over it again.
const float SOLID_ALPHA = 0.35;

vec2 hash(vec2 cell) {
    vec3 p = fract(vec3(cell.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yzx + 33.33);
    return fract((p.xx + p.yz) * p.zy);
}

float cells(vec2 uv) {
    vec2 base = floor(uv);
    vec2 fraction = fract(uv);
    float first = 8.0;
    float second = 8.0;
    for (int y = -1; y <= 1; ++y) {
        for (int x = -1; x <= 1; ++x) {
            vec2 neighbor = vec2(float(x), float(y));
            vec2 offset = neighbor + 0.15 + 0.7 * hash(base + neighbor) - fraction;
            float d = dot(offset, offset);
            second = min(second, max(first, d));
            first = min(first, d);
        }
    }
    return 1.0 - smoothstep(0.025, 0.18, second - first);
}

vec2 flow(vec3 p, float spin, float speed) {
    float w = p.z - Age * speed;
    float phase = spin * Age + 3.2 * p.z + Seed + 0.6 * sin(4.0 * w + Seed);
    return vec2(w, dot(p.xy, vec2(cos(phase), sin(phase))));
}

void main() {
    // The box's far side is drawn, so that an eye inside it sees the beam too; where the ray comes in is worked out.
    vec3 ray = normalize(localPos - Eye);
    vec3 safe = mix(vec3(1.0e-6), ray, step(vec3(1.0e-6), abs(ray)));
    float extent = BeamRadius * EXTENT_RADII;
    vec3 a = (vec3(-extent, -extent, 0.0) - Eye) / safe;
    vec3 b = (vec3(extent, extent, BeamLength) - Eye) / safe;
    vec3 low = min(a, b);
    vec3 high = max(a, b);
    float enter = max(max(low.x, max(low.y, low.z)), 0.0);
    bool missed = enter >= min(high.x, min(high.y, high.z));

    vec3 local = Eye + ray * enter;
    float side2 = max(dot(ray.xy, ray.xy), 1.0e-6);
    float cap = (ray.z > 0.0 ? BeamLength - local.z : local.z) / max(abs(ray.z), 1.0e-5);
    float mid = clamp(-dot(local.xy, ray.xy) / side2, 0.0, max(cap, 0.0));
    vec3 near = local + ray * mid;
    float z = near.z;
    vec2 crossPoint = near.xy / BeamRadius;
    float r = length(crossPoint);
    float profile = mix(r, max(abs(crossPoint.x), abs(crossPoint.y)), 0.60);
    float side = dot(crossPoint, vec2(-ray.y, ray.x)) / sqrt(side2);
    float foot = clamp(fwidth(r), 0.01, 0.7);
    float pixel = max(fwidth(side), 1.0e-4);
    if (missed) discard;
    float detail = 1.0 - smoothstep(0.12, 0.55, foot);
    float along = clamp(z / BeamLength, 0.0, 1.0);

    // Whole tiles change to the finer size, each at a distance of its own: no seam and nothing blurred between two sizes.
    vec2 tile = vec2(z * 8.0, side * 4.0);
    float wanted = log2(max(TEXEL_RADII / (pixel * TEXEL_PIXELS), 1.0));
    float finer = exp2(clamp(floor(wanted + 0.25 + 0.5 * hash(floor(tile) + 41.0).x), 0.0, MOST_HALVINGS));
    // The long grains and the glints give the beam its look: they are halved once at most, and only from very near.
    float grains = max(0.5 * finer, 1.0);

    vec2 noise = hash(floor(tile * finer) + Seed);
    float edge = along * 0.64 + 0.35 * noise.x - Dissolve * 1.10 + 0.09;
    if (edge < 0.0) discard;
    float ember = 1.0 - smoothstep(0.0, 0.1, edge);
    float pulse = exp(-14.0 * abs(along - Age * 0.52 + 0.03));
    float fade = (1.0 - smoothstep(0.74, 1.0, Dissolve)) * smoothstep(0.0, 0.07, edge);
    float shell = 0.94 + pulse * 0.16 + (noise.y - 0.5) * 0.14;
    float coverage = 1.0 - smoothstep(shell - foot, shell + foot, profile);
    float halo = max(0.0, 1.0 - profile / EXTENT_RADII);
    halo *= 0.55 * halo;

    float unit = BeamRadius / sqrt(side2);
    float skin = max(0.0, mid - unit * sqrt(max(1.0 - r * r, 0.0)));
    vec3 colour;
    float alpha;
    if (coverage < 0.005) {
        // Long thin grains flying past, and square flecks that peel off the pulse.
        float streak = step(0.91, hash(vec2(floor(side * 8.0 * grains + Seed), floor((z - Age * 0.86) * 3.0))).x);
        float spark = streak * detail * (1.0 - smoothstep(1.42, 2.15, profile));
        float flake = hash(floor(vec2(z * 24.0, side * 5.0) * finer) + Seed).y;
        spark += step(0.91, flake) * (0.33 + 0.64 * pulse) * detail * (1.0 - smoothstep(1.55, 2.25, profile));
        spark = min(spark, 1.0);
        colour = mix(HONEY, IVORY, spark);
        alpha = (halo + 0.78 * spark) * fade;
    } else {
        // Only the material is snapped to texels, never the outline or the clock.
        vec3 grid = vec3(1.0 / (TEXEL_RADII * BeamRadius), 1.0 / (TEXEL_RADII * BeamRadius), 32.0) * finer;
        vec3 texel = vec3(TEXEL_RADII, TEXEL_RADII, 1.0 / 32.0) / finer;
        vec3 outer = (floor((local + ray * skin) * grid) + 0.5) * texel;
        vec3 inner = local + ray * max(0.0, mid - unit * sqrt(max(0.49 - r * r, 0.0)));
        inner = (floor(inner * grid) + 0.5) * texel;
        vec2 deep = flow(inner, 0.33, 0.19);
        vec2 surface = flow(outer, -0.52, 0.40);
        float molten = sin(6.5 * deep.x + 3.3 * deep.y) * 0.26 + sin(14.0 * deep.x - 3.6 * deep.y) * 0.21 + 0.50;
        float vein = cells(vec2(surface.x * 1.85, surface.y * 1.95 + deep.y * 0.45) + Seed);
        float glint = hash(floor(vec2((outer.z - Age * 0.68) * 5.0, surface.y * 8.0) * grains)).x;
        float current = 1.0 - smoothstep(0.10, 0.25, abs(deep.y + 0.24 * sin(7.0 * deep.x + Seed)));
        // Rounding down makes 1.2.3's core wider by half a texel; the finer steps keep that width.
        float core = floor(profile * 8.0 * finer) * 0.125 / finer - 0.0625 * (1.0 - 1.0 / finer);
        float heart = 1.0 - smoothstep(0.08, 0.20 + 0.27 * molten, core);
        float rim = smoothstep(0.76, 0.94, profile);
        float level = floor(molten * 5.0 + 0.5) / 5.0;

        colour = mix(AMBER, HONEY, mix(0.11 + LIFTED * min(wanted, 1.0), 1.0, level));
        colour = mix(colour, GOLD, 0.8 * current);
        colour = mix(colour, IVORY, (0.68 + 0.29 * level) * heart);
        colour = mix(colour, mix(GOLD, IVORY, level), vein);
        colour = mix(colour, IVORY, 0.9 * step(0.93, glint));
        colour = mix(colour, GOLD, 0.68 * rim);
        colour = mix(mix(HONEY, IVORY, heart), colour, detail);
        colour = mix(colour, IVORY, clamp(max(pulse * 0.72, ember), 0.0, 1.0));
        alpha = min(1.0, coverage + halo) * fade;
    }

    alpha = clamp(alpha, 0.0, 1.0) * Opacity * linear_fog_fade(vertexDistance, FogStart, FogEnd);
    bool solidOnly = SolidOnly > 0.5;
    if (alpha < (solidOnly ? SOLID_ALPHA : 1.0 / 255.0) || (solidOnly && coverage < 0.5)) discard;
    // The Stand queue lays its surfaces over the world with the colour multiplied by its coverage already.
    fragColor = vec4(colour * alpha, alpha);

    vec3 entry = Eye + ray * max(solidOnly ? enter + skin : enter, DEPTH_NOT_NEARER_THAN);
    vec4 clip = ProjMat * ModelViewMat * vec4(Start + Across * entry.x + Up * entry.y + Axis * entry.z, 1.0);
    gl_FragDepth = clamp(0.5 * clip.z / clip.w + 0.5, 0.0, 1.0);
}
