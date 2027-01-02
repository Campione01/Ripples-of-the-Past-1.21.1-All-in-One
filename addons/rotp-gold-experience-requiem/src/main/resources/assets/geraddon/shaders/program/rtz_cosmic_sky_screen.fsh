#version 150
// Return to Zero's cosmos mixed over the whole image: what is left for a shader pack the shell cannot serve
// (GerRtzVoidShell.needsOldMix). A post program cannot import: from here to "end of rtz_cosmos.glsl" stands that file,
// word for word; the migration contract compares the two.
// Return to Zero's cosmos: a violet spiral nebula, two veils of gas and ten populations of stars, far ones slow and small, near ones
// quick and large. From RotP-GoldExperienceRequiem 1.2.3 by Inza, assets/geraddon/shaders/program/rtz_cosmic_sky.fsh (GPL-3.0);
// changed: names prefixed, brought from GLSL 1.20 to 3.30, the golden modes left out, the ray and the envelope are arguments.
//
// dir is a unit vector in world space, time the age in ticks with the partial tick.

const float GerRtz_DEEP_CLOUD_SPEED = 0.0065;
const float GerRtz_MID_CLOUD_SPEED = 0.0210;
const float GerRtz_NEAR_CLOUD_SPEED = 0.0460;

float GerRtz_hash3(vec3 p) {
    return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453123);
}

float GerRtz_valueNoise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);

    float n000 = GerRtz_hash3(i + vec3(0.0, 0.0, 0.0));
    float n100 = GerRtz_hash3(i + vec3(1.0, 0.0, 0.0));
    float n010 = GerRtz_hash3(i + vec3(0.0, 1.0, 0.0));
    float n110 = GerRtz_hash3(i + vec3(1.0, 1.0, 0.0));
    float n001 = GerRtz_hash3(i + vec3(0.0, 0.0, 1.0));
    float n101 = GerRtz_hash3(i + vec3(1.0, 0.0, 1.0));
    float n011 = GerRtz_hash3(i + vec3(0.0, 1.0, 1.0));
    float n111 = GerRtz_hash3(i + vec3(1.0, 1.0, 1.0));

    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

// Turns the lattice between octaves, so that the clouds share no grid axes.
const mat3 GerRtz_LATTICE = mat3(
     2.0 / 3.0,  2.0 / 3.0, -1.0 / 3.0,
    -1.0 / 3.0,  2.0 / 3.0,  2.0 / 3.0,
     2.0 / 3.0, -1.0 / 3.0,  2.0 / 3.0
);

mat3 GerRtz_rotY(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat3(
         c, 0.0, s,
       0.0, 1.0, 0.0,
        -s, 0.0, c
    );
}

float GerRtz_clouds(vec3 p) {
    float n = 0.50 * GerRtz_valueNoise3(p);
    p = GerRtz_LATTICE * p * 2.03;
    n += 0.25 * GerRtz_valueNoise3(p);
    p = GerRtz_LATTICE * p * 2.07;
    n += 0.14 * GerRtz_valueNoise3(p);
    p = GerRtz_LATTICE * p * 2.02;
    n += 0.07 * GerRtz_valueNoise3(p);
    p = GerRtz_LATTICE * p * 2.11;
    return n + 0.04 * GerRtz_valueNoise3(p);
}

vec3 GerRtz_deepNebula(vec3 dir, float time) {
    // A tilted axis keeps the arms in sight when one looks level; turning the vector itself has no seam and no poles.
    vec3 orbit = GerRtz_rotY(-time * GerRtz_DEEP_CLOUD_SPEED) * dir;
    vec3 axis = vec3(orbit.x, 0.48 * orbit.y - 0.87727 * orbit.z, 0.87727 * orbit.y + 0.48 * orbit.z);
    float evolution = time * 0.00324;
    vec3 offset = vec3(2.4, -1.2, evolution + 0.7);
    float bend = GerRtz_clouds(axis * 2.7 + offset) - 0.5;
    vec3 spiral = GerRtz_rotY(3.4 * axis.y + 0.93 * bend) * axis;
    float distanceToArm = abs(spiral.x + 0.48 * bend);
    float arms = 1.0 - smoothstep(0.03, 0.69, distanceToArm);

    vec3 flow = GerRtz_rotY(1.75 * axis.y + 0.62 * bend) * axis;
    vec3 gas = flow * vec3(4.7, 3.6, 3.1) + offset + 0.75 * bend;
    float plume = GerRtz_clouds(gas);
    float detail = GerRtz_clouds(2.8 * gas + 1.3 * axis - 2.0 * offset);
    float knots = GerRtz_clouds(27.0 * axis + 1.45 * gas + vec3(1.3, 4.1, -7.6));
    float density = 0.51 * plume + 0.19 * detail + 0.22 * knots + 0.22 * arms;
    float glow = smoothstep(0.24, 0.83, density);
    float mass = smoothstep(0.42, 0.88, density);
    float light = smoothstep(0.65, 0.94, density + 0.18 * (knots - 0.5));
    float blue = smoothstep(0.30, 0.63, GerRtz_clouds(2.9 * orbit - offset));
    float rose = smoothstep(0.55, 0.77, GerRtz_clouds(3.4 * axis + offset.zxy));

    vec3 color = vec3(0.012, 0.006, 0.042);
    color += mix(vec3(0.135, 0.022, 0.300), vec3(0.048, 0.045, 0.290), blue) * glow;
    color += mix(vec3(0.360, 0.085, 0.530), vec3(0.137, 0.140, 0.560), blue) * mass;
    color += vec3(0.61, 0.014, 0.16) * rose * mass;
    color += mix(vec3(0.60, 0.36, 0.43), vec3(0.51, 0.81, 0.96), blue) * light;
    return color;
}

// Gas between the populations of stars: it veils only what is behind it.
vec3 GerRtz_throughCloud(vec3 behind, vec3 dir, float phase, float nearWeight) {
    vec3 drift = GerRtz_rotY(-phase) * dir;
    vec3 folded = GerRtz_rotY(0.85 * drift.y) * drift;
    vec3 p = folded * mix(vec3(4.8, 5.1, 5.7), vec3(6.3, 14.1, 7.0), nearWeight);
    p += mix(vec3(3.6, -2.7, 1.9), vec3(-1.8, 5.6, 3.2), nearWeight);

    float mass = GerRtz_clouds(p);
    float strands = GerRtz_valueNoise3(GerRtz_LATTICE * p * 3.15);
    float gossamer = smoothstep(0.52, 0.83, mass + 0.19 * (strands - 0.5));
    float shadow = smoothstep(0.51, 0.78, 1.0 - mass);
    float hot = smoothstep(0.62, 0.92, mass + 0.15 * (strands - 0.5));
    float pink = smoothstep(0.35, 0.69, GerRtz_valueNoise3(p * 0.52));
    vec3 glow = mix(vec3(0.095, 0.28, 0.68), vec3(0.64, 0.085, 0.48), pink);
    vec3 core = mix(vec3(0.41, 0.76, 0.97), vec3(0.96, 0.42, 0.53), pink);

    float strength = mix(1.0, 0.44, nearWeight);
    float opacity = strength * (0.48 * shadow + 0.30 * gossamer);
    return behind * (1.0 - opacity) + strength * (glow * gossamer + 0.69 * core * hot);
}

// scale is the frequency of the grid: a smaller one makes larger lights. The one speed gives the orbit and the length of the trail.
vec3 GerRtz_starBand(vec3 dir, float time, float speed, float scale, float threshold, float brightness) {
    vec3 ray = GerRtz_rotY(-time * speed) * dir;
    vec3 position = (GerRtz_LATTICE * ray) * scale + vec3(0.23, 0.61, 0.34);
    vec3 cell = floor(position);
    vec3 q = fract(position) - 0.5;

    // Along the sphere's own tangent, which tends to zero at the poles: no direction has to be made up there.
    vec3 tangent = GerRtz_LATTICE * vec3(-ray.z, 0.0, ray.x);
    float along = dot(q, tangent);
    float proximity = smoothstep(0.006, 0.070, speed);
    float elongation = mix(0.18, 0.925, sqrt(proximity));
    float radius2 = dot(q, q) - elongation * along * along;
    float head = exp2(-75.0 * radius2);
    float glow = exp2(-17.0 * radius2);
    float tail = 1.0 - smoothstep(-0.26, 0.16, along);

    // Value and slope vanish on every face of the cell, also for long trails.
    vec3 mask = 1.0 - smoothstep(vec3(0.31), vec3(0.50), abs(q));
    float intensity = smoothstep(threshold, 1.0, GerRtz_hash3(cell));
    intensity *= mask.x * mask.y * mask.z * brightness;
    vec3 tint = mix(vec3(0.36, 0.78, 1.00), vec3(1.00, 0.57, 0.97), GerRtz_hash3(cell.zxy + 7.0));
    vec3 white = mix(vec3(1.0), tint, 0.22 * proximity);
    float trail = 0.20 + 0.25 * tail + 0.46 * proximity * tail;
    return intensity * (white * 1.60 * head + tint * glow * trail);
}

/** The cosmos along dir, as a display colour: it may pass 1 at the brightest stars. */
vec3 GerRtzCosmosDisplay(vec3 dir, float time) {
    vec3 color = GerRtz_deepNebula(dir, time);
    color += GerRtz_starBand(dir, time, 0.0080, 213.4, 0.972, 0.61);
    color += GerRtz_starBand(dir, time, 0.0095, 185.8, 0.969, 0.65);
    color += GerRtz_starBand(dir, time, 0.0115, 162.2, 0.964, 0.71);
    color += GerRtz_starBand(dir, time, 0.0140, 141.9, 0.963, 0.78);

    color = GerRtz_throughCloud(color, dir, time * GerRtz_MID_CLOUD_SPEED, 0.0);
    color += GerRtz_starBand(dir, time, 0.0180, 111.7, 0.956, 0.87);
    color += GerRtz_starBand(dir, time, 0.0230,  92.6, 0.950, 0.93);
    color += GerRtz_starBand(dir, time, 0.0300,  74.2, 0.951, 1.01);

    color = GerRtz_throughCloud(color, dir, time * GerRtz_NEAR_CLOUD_SPEED, 1.0);
    color += GerRtz_starBand(dir, time, 0.0410,  56.3, 0.953, 1.12);
    color += GerRtz_starBand(dir, time, 0.0570,  42.8, 0.959, 1.16);
    color += GerRtz_starBand(dir, time, 0.0770,  31.2, 0.963, 1.23);
    return color;
}

/**
 * What stands there while it comes and goes, envelope 0 to 1: a dark violet veil that clears into the cosmos. It is opaque from the
 * first moment; mixed with the world instead, a shader pack's horizon would show through during both fades.
 */
vec3 GerRtzCosmosFading(vec3 color, float envelope) {
    vec3 veil = vec3(0.105, 0.054, 0.190) + vec3(0.24, 0.19, 0.35) * color;
    return mix(veil, color, smoothstep(0.0, 1.0, envelope));
}
// end of rtz_cosmos.glsl

uniform sampler2D DiffuseSampler;
// Not "Time": vanilla's PostPass writes its own looping clock into a uniform of that name.
uniform float ElapsedTicks;
uniform float Alpha;
uniform vec3 CameraLook;
uniform vec3 CameraUp;
uniform vec3 CameraRight;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 localDir = normalize(vec3(texCoord * 2.0 - 1.0, -1.0));
    vec3 dir = normalize(
        CameraRight * localDir.x +
        CameraUp * localDir.y +
        CameraLook * (-localDir.z)
    );
    vec3 color = GerRtzCosmosDisplay(dir, ElapsedTicks);
    vec3 scene = texture(DiffuseSampler, texCoord).rgb;
    fragColor = vec4(mix(scene, color, clamp(Alpha, 0.0, 1.0)), 1.0);
}
