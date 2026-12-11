#version 330 core
// The cosmos past the critical point (ADDENDUM-62 B.3): deep space with three shells of stars at different depths that
// part as the viewer falls towards a spiral galaxy lying obliquely below ahead, its arms turning faster within than
// without; faint gas, three planets lit by the galaxy, the near dust streaming past after the crossing; at the end the
// galaxy's light engulfs it all. Light is summed in HDR and brought into range once, so bright cores burn out to white.
// Drawn as the sky without shaders, and over a shader pack's final image where the void shell shows.

uniform sampler2D Sampler0;
uniform mat4 InvViewProj;
uniform float PixelAngle;
uniform vec2 MaskSize;
uniform int UseMask;
uniform int MarkerA;
uniform int MarkerB;
uniform vec3 HoleDir;
uniform vec3 NebulaUp;
uniform float Seconds;
uniform float Reveal;
uniform float Engulf;
uniform float Travel;
uniform float DustSpeed;
uniform float Approach;

in vec2 texCoord;
out vec4 fragColor;

#define saturate(x) clamp(x, 0.0, 1.0)
#define PI 3.14159265
#define TAU 6.28318531

bool isMarked(float depth) {
    uint bits = floatBitsToUint(depth);
    return bits == uint(MarkerA) || bits == uint(MarkerB);
}

float coverage(vec2 uv) {
    if (UseMask == 0) return 1.0;
    ivec2 last = ivec2(MaskSize) - 1;
    vec2 p = uv * MaskSize - 0.5;
    ivec2 c = ivec2(floor(p));
    vec2 f = p - floor(p);
    float m[16];
    for (int j = 0; j < 4; j++) {
        for (int i = 0; i < 4; i++) {
            m[i + j * 4] = isMarked(texelFetch(Sampler0, clamp(c + ivec2(i - 1, j - 1), ivec2(0), last), 0).r) ? 1.0 : 0.0;
        }
    }
    float e00 = min(min(min(m[0], m[1]), min(m[2], m[4])), min(min(m[5], m[6]), min(min(m[8], m[9]), m[10])));
    float e10 = min(min(min(m[1], m[2]), min(m[3], m[5])), min(min(m[6], m[7]), min(min(m[9], m[10]), m[11])));
    float e01 = min(min(min(m[4], m[5]), min(m[6], m[8])), min(min(m[9], m[10]), min(min(m[12], m[13]), m[14])));
    float e11 = min(min(min(m[5], m[6]), min(m[7], m[9])), min(min(m[10], m[11]), min(min(m[13], m[14]), m[15])));
    return mix(mix(e00, e10, f.x), mix(e01, e11, f.x), f.y);
}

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

float noise2(vec2 p, uint seed) {
    vec2 i = floor(p);
    vec2 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 b = ivec2(i) + 65536;
    float a = float(hash3(uvec3(uvec2(b), seed)).x);
    float c = float(hash3(uvec3(uvec2(b + ivec2(1, 0)), seed)).x);
    float d = float(hash3(uvec3(uvec2(b + ivec2(0, 1)), seed)).x);
    float e = float(hash3(uvec3(uvec2(b + ivec2(1, 1)), seed)).x);
    return mix(mix(a, c, f.x), mix(d, e, f.x), f.y) * (1.0 / 4294967296.0);
}

float fbm2(vec2 p, uint seed) {
    float sum = 0.0;
    float amplitude = 0.5;
    mat2 turn = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 4; i++) {
        sum += amplitude * noise2(p, seed + uint(i) * 101u);
        p = turn * p * 2.03 + 1.7;
        amplitude *= 0.5;
    }
    return sum / 0.9375;
}

float mihNoise3(vec3 p) {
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

// One shell of stars: at most one per cell of a 3D grid, kept only near the unit sphere (no seam, no pole); a shell too
// fine for the pixel fades out. {@code least} is the narrowest a star is drawn, in radians; {@code twinkle} lets each
// glint of dust come and go at its own pace.
vec3 starLayer(vec3 d, float cells, float seed, float fill, float gain, float least, float twinkle) {
    float sigmaCells = max(PixelAngle * 0.75, least) * cells;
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
        magnitude *= 1.0 - twinkle * (0.5 + 0.5 * sin(Seconds * (1.5 + 3.0 * r.x) + r.y * 40.0));
        sum += blackbody(mix(4500.0, 16000.0, r2.z)) * magnitude * exp(-q);
    }
    return sum * fade;
}

// Where the ray from a viewer moved {@code moved} along {@code ahead} (inside the unit shell) meets the shell.
vec3 throughShell(vec3 d, vec3 ahead, float moved) {
    vec3 x = ahead * moved;
    float b = dot(x, d);
    float c = dot(x, x) - 1.0;
    float s = -b + sqrt(max(b * b - c, 0.0));
    return normalize(x + d * s);
}

// The near dust: soft motes on a shell the viewer moves through towards {@code ahead}, each drawn as a streak behind it
// (towards where the viewer is heading, which it moves away from) {@code streak} radians long per unit of its angle's
// sine, so a fast flight smears it and a drift leaves it round.
vec3 dustLayer(vec3 d, vec3 ahead, float moved, float streak, float cells, float seed, float fill, float gain,
        float least) {
    vec3 dir = throughShell(d, ahead, moved);
    float sigma = max(PixelAngle * 0.75, least) * cells;
    vec3 g = dir * cells;
    ivec3 base = ivec3(floor(g - 0.5));
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        ivec3 cell = base + ivec3(i & 1, (i >> 1) & 1, (i >> 2) & 1);
        uvec3 h = hash3(uvec3(cell + 32768) + uvec3(uint(seed)));
        vec3 r = vec3(h) * (1.0 / 4294967296.0);
        vec3 star = vec3(cell) + 0.2 + r * 0.6;
        float len = length(star);
        if (abs(len - cells) > 0.2) continue;
        vec3 r2 = vec3(hash3(h + 7u)) * (1.0 / 4294967296.0);
        if (r2.x > fill) continue;
        vec3 mote = star / len;
        vec3 off = mote * cells - g;
        vec3 outward = mote - ahead * dot(mote, ahead);
        float spread = length(outward);
        vec3 along = spread > 1.0e-4 ? outward / spread : vec3(0.0);
        float trail = min(0.4, streak * spread * cells);
        float a = dot(off, along);
        vec3 across = off - along * a;
        float stretched = a > 0.0 ? a / (sigma + trail) : a / sigma;
        float q = 0.5 * stretched * stretched + 0.5 * dot(across, across) / (sigma * sigma);
        if (q > 7.0) continue;
        float magnitude = gain * min(pow(max(r2.y, 1.0e-3), -0.9), 20.0) * sigma / (sigma + 0.5 * trail);
        sum += blackbody(mix(6000.0, 16000.0, r2.z)) * magnitude * exp(-q);
    }
    return sum;
}

vec2 turned(vec2 p, float angle) {
    float c = cos(angle);
    float s = sin(angle);
    return vec2(c * p.x - s * p.y, s * p.x + c * p.y);
}

// The spiral galaxy in its own disc's coordinates, {@code r} in units of its radius.
vec3 galaxy(vec2 p, float pixel) {
    float r = length(p);
    if (r > 2.4) return vec3(0.0);
    // the disc turns faster within than without, winding its arms over time
    float spin = 0.085 / (r + 0.25) * Seconds;
    vec2 q = turned(p, spin);
    float theta = atan(q.y, q.x);
    float warp = 2.2 * (fbm2(q * 1.8 + 3.1, 11u) - 0.5) + 0.6 * (fbm2(q * 5.0 + 1.3, 13u) - 0.5);
    float phase = 2.0 * (theta - 3.73 * log(max(r, 0.015))) + warp;
    float trunk = pow(0.5 + 0.5 * cos(phase), 2.2);
    // feathered spurs between the arms
    float spur = 0.35 * pow(0.5 + 0.5 * cos(phase * 1.5 + 2.0 * warp), 6.0);
    float arm = trunk + spur * (1.0 - trunk);
    float clump = fbm2(q * 7.5 + 9.3, 23u);
    float disc = exp(-r / 0.36) * (1.0 - smoothstep(1.2, 2.4, r));
    float bulge = 3.2 * exp(-pow(r / 0.055, 0.9)) + 0.7 * exp(-r / 0.12);

    // dust on the inner side of each arm, darker where the disc lies nearer the viewer
    float lane = pow(0.5 + 0.5 * cos(phase - 0.95), 7.0) * smoothstep(0.05, 0.22, r) * exp(-r / 0.7);
    float depth = 2.4 * lane * (0.45 + fbm2(q * 6.0 - 4.0, 37u)) * (p.y < 0.0 ? 1.0 : 0.55);
    float clear = exp(-depth);

    vec3 innerArm = vec3(0.95, 0.56, 0.84);
    vec3 outerArm = vec3(0.48, 0.78, 1.0);
    vec3 armColor = mix(innerArm, outerArm, smoothstep(0.22, 0.8, r));
    vec3 light = vec3(1.0, 0.86, 0.62) * bulge;
    light += armColor * disc * arm * (0.55 + 0.9 * clump) * 1.9 * clear;
    light += vec3(0.70, 0.76, 0.98) * disc * 0.16 * (0.6 + 0.8 * clump) * clear;
    // ionised hydrogen in knots along the arms
    float knots = smoothstep(0.66, 0.92, noise2(q * 26.0, 41u)) * arm * disc;
    light += vec3(1.0, 0.45, 0.62) * knots * 2.2 * clear;
    // the disc's own stars, resolved as fine sparks
    vec2 grid = q * 150.0;
    vec2 cell = floor(grid);
    uvec3 h = hash3(uvec3(uvec2(ivec2(cell) + 65536), 59u));
    vec2 spot = cell + 0.15 + vec2(h.xy) * (0.7 / 4294967296.0);
    float size = max(pixel * 150.0 * 0.8, 0.06);
    float spark = exp(-dot(grid - spot, grid - spot) / (2.0 * size * size));
    float keep = step(float(h.z) * (1.0 / 4294967296.0), 0.45 * arm + 0.04);
    light += mix(vec3(0.7, 0.85, 1.0), vec3(1.0, 0.8, 0.95), float(h.x & 1u)) * spark * keep * disc * 2.0;
    // the faint halo
    light += vec3(0.45, 0.55, 1.0) * 0.05 * exp(-r / 1.1);
    return light;
}

// A planet of angular radius {@code radius} at {@code centre}, lit from {@code sunward}: its light and how much of the
// pixel it covers.
vec4 planet(vec3 d, vec3 centre, float radius, vec3 sunward, vec3 albedo, vec3 air) {
    float cosAngle = dot(d, centre);
    float angle = acos(clamp(cosAngle, -1.0, 1.0));
    float edge = max(PixelAngle, radius * 0.02);
    float cover = 1.0 - smoothstep(radius - edge, radius + edge, angle);
    float rim = exp(-pow((angle - radius) / (radius * 0.08 + edge), 2.0));
    if (cover <= 0.0 && rim < 0.01) return vec4(0.0);
    vec3 t1 = normalize(cross(centre, abs(centre.y) < 0.95 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
    vec3 t2 = cross(centre, t1);
    vec2 disc = vec2(dot(d, t1), dot(d, t2)) / sin(radius);
    float z = sqrt(max(1.0 - dot(disc, disc), 0.0));
    vec3 normal = normalize(t1 * disc.x + t2 * disc.y - centre * z);
    float lit = max(dot(normal, sunward), 0.0);
    float terminator = smoothstep(-0.08, 0.25, dot(normal, sunward));
    vec3 surface = albedo * (lit * 0.9 + 0.012) * terminator + albedo * 0.004;
    vec3 glow = air * pow(1.0 - z, 3.0) * (0.25 + lit) * 1.2;
    vec3 halo = air * rim * smoothstep(-0.3, 0.6, dot(normalize(d - centre * cosAngle + 1.0e-5), sunward)) * 0.5;
    return vec4((surface + glow) * cover + halo, cover);
}

void main() {
    float cover = coverage(texCoord);
    if (cover <= 0.0) discard;
    vec4 far = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);

    // the galaxy's frame: its centre ahead and below, its up the world's
    vec3 c = normalize(HoleDir);
    vec3 up = normalize(NebulaUp - c * dot(NebulaUp, c));
    vec3 right = cross(c, up);
    float facing = dot(d, c);
    float fromCentre = acos(clamp(facing, -1.0, 1.0));

    // deep space, a little bluer towards the galaxy
    vec3 color = vec3(0.0015, 0.0018, 0.0042) + vec3(0.006, 0.004, 0.013) * exp(-fromCentre * 1.4);

    // faint gas across the sky
    float gas = mihNoise3(d * 2.4 + 7.0) * 0.6 + mihNoise3(d * 5.3 - 3.0) * 0.4;
    float gasB = mihNoise3(d * 3.7 + 19.0);
    color += vec3(0.10, 0.55, 0.62) * 0.035 * smoothstep(0.52, 0.82, gas);
    color += vec3(0.75, 0.22, 0.58) * 0.03 * smoothstep(0.58, 0.86, gasB) * smoothstep(0.35, 0.7, gas);

    // three shells of stars at different depths, parting from the galaxy as the viewer falls towards it
    color += starLayer(d, 17.0, 211.0, 0.55, 0.020, 0.0006, 0.0);
    color += starLayer(throughShell(d, c, min(Travel * 0.0015, 0.5)), 37.0, 223.0, 0.62, 0.016, 0.0006, 0.0);
    color += starLayer(throughShell(d, c, min(Travel * 0.004, 0.75)), 79.0, 227.0, 0.62, 0.011, 0.0006, 0.0);
    // fine star dust, bluer than the stars
    color += starLayer(throughShell(d, c, min(Travel * 0.002, 0.6)), 160.0, 233.0, 0.5, 0.005, 0.0006, 0.7) * vec3(0.6, 1.0, 1.15);

    // the galaxy, lying below ahead and tilted towards the viewer
    if (facing > 0.22) {
        vec2 sky = vec2(dot(d, right), dot(d, up)) / facing;
        vec2 inPlane = turned(sky, radians(-16.0));
        float radius = 0.72 * (1.0 + 0.12 * Approach);
        vec2 p = vec2(inPlane.x, inPlane.y / cos(radians(64.0))) / radius;
        color += galaxy(p, PixelAngle / (facing * facing * radius)) * smoothstep(0.22, 0.42, facing);
    }

    // three planets, lit by the galaxy, drifting outward as the viewer falls
    float outward = Travel * 0.0006;
    vec3 p1 = normalize(c + up * (0.95 + outward) - right * (0.62 + outward));
    vec3 p2 = normalize(c + right * (1.05 + outward) + up * (0.25 + outward));
    vec3 p3 = normalize(c + up * (2.1 + outward) + right * 0.35);
    vec4 planet1 = planet(d, p1, radians(2.2), normalize(c - p1 * dot(c, p1) * 0.6), vec3(0.10, 0.28, 0.85), vec3(0.35, 0.75, 1.0));
    color = mix(color, vec3(0.0), planet1.a) + planet1.rgb;
    vec4 planet2 = planet(d, p2, radians(1.2), normalize(c - p2 * dot(c, p2) * 0.6), vec3(0.12, 0.62, 0.68), vec3(0.4, 0.95, 0.9));
    color = mix(color, vec3(0.0), planet2.a) + planet2.rgb;
    vec4 planet3 = planet(d, p3, radians(0.8), normalize(c - p3 * dot(c, p3) * 0.6), vec3(0.55, 0.6, 0.72), vec3(0.7, 0.8, 1.0));
    color = mix(color, vec3(0.0), planet3.a) + planet3.rgb;

    // the near dust: two staggered shells so that it streams without end, smeared along its flight while it is fast
    vec3 dust = vec3(0.0);
    for (int wave = 0; wave < 2; wave++) {
        float cycle = Travel * 0.011 + float(wave) * 0.5;
        float age = fract(cycle);
        float seed = 401.0 + 37.0 * (floor(cycle) * 2.0 + float(wave));
        dust += dustLayer(d, c, age * 0.85, 0.012 * DustSpeed, 14.0, seed, 0.5, 0.08, 0.0025) * sin(PI * age);
    }
    vec3 nearDust = dust * vec3(0.85, 0.92, 1.0) * (0.55 + 1.2 * saturate(DustSpeed - 0.25));

    // the end: the galaxy's core flares and its light, split like a prism at its edges, floods the sky
    if (Engulf > 0.0) {
        float e2 = Engulf * Engulf;
        color += vec3(1.0, 0.95, 0.88) * e2 * (8.0 * exp(-fromCentre / (0.02 + 0.35 * Engulf))
                + 2.0 * exp(-fromCentre / (0.2 + 1.2 * Engulf)));
        vec2 around = normalize(vec2(dot(d, right), dot(d, up)) + 1.0e-5);
        vec3 rays = vec3(noise2(around * 19.0 + Seconds * 0.12, 71u), noise2(around * 19.6 + Seconds * 0.12, 71u),
                noise2(around * 20.4 + Seconds * 0.12, 71u));
        float broken = 0.4 + 0.6 * noise2(around * 7.0 - Seconds * 0.05, 73u);
        color += pow(rays, vec3(2.0)) * broken * e2 * 1.6 * exp(-fromCentre / (0.25 + 0.8 * Engulf));
        color += vec3(1.0, 0.96, 0.9) * 1.2 * e2 * e2;
    }

    // the dust streams past from the crossing on, the rest comes up from under the flash
    color = color * Reveal + nearDust * (0.6 + 0.4 * Reveal);
    color = 1.0 - exp(-color);
    fragColor = vec4(color, cover);
}
