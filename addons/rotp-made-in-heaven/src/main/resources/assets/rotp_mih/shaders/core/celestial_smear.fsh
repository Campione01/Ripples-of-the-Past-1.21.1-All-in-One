#version 330 core
// The sun and the moon as an eye sees them race (PFB-17). What an eye has seen fades from it in a moment, so a body draws its light out
// behind it along its path: slowly turning it is vanilla's own picture, faster a round light with a tail, and once the days run into one
// another a ring. Each pixel adds up how long the eye has seen each part of the body in this place. Towards the horizon the trail turns
// red and dim, as any light that comes through so much air, and below it there is none.
// Without a shader pack it is added as light to the sky. Over a pack that draws its own sun it is the same light in that sun's colour,
// which SunLook has noted for every height, laid into the finished picture (Sampler1) where its mask says the sky shows, and behind its
// clouds; it only ever makes that picture brighter. The pack's sun itself, which rests by then, is smaller than the ring's white core.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sun;
uniform sampler2D Moon;
uniform sampler2D MoonMean;
uniform sampler2D Look;
uniform sampler2D Profile;
uniform vec3 Widths;
uniform mat4 InvViewProj;
uniform vec2 MaskSize;
uniform int UseMask;
uniform int UseBackdrop;
uniform int UsePictures;  // vanilla's sun and moon belong to this sky: a mod's own has others, and only the trail is added to it
uniform int MarkerA;
uniform int MarkerB;
uniform vec3 PathE1;
uniform vec3 PathE2;
uniform float AngleNow;
uniform float DayNow;     // day ticks since noon
uniform float Tail;       // day ticks an eye keeps
uniform float Even;       // how far the days run into one another
uniform float Round;      // how far a body is the round trail of its motion
uniform float Reach;      // how far its light reaches back, in radians, a whole turn at most
uniform vec3 SunAt;       // where the pack's own sun is
uniform vec2 MoonCell;
uniform float MoonMix;
uniform float Light;

in vec2 texCoord;
out vec4 fragColor;

#define PI 3.14159265
#define TAU 6.28318531
#define DAY 24000.0
#define DISCS 28
#define MOON_DISCS 6
#define WIDEST 0.30
#define SUN_POWER 0.80
#define MOON_SHARE vec3(0.055, 0.068, 0.090)

bool isMarked(float depth) {
    uint bits = floatBitsToUint(depth);
    return bits == uint(MarkerA) || bits == uint(MarkerB);
}

// How much of this display pixel is sky: the mask eroded by one pixel, so that an edge the upscaler moved never lights
// a hill or a creature.
float coverage(vec2 uv) {
    if (UseMask == 0) return 1.0;
    ivec2 last = ivec2(MaskSize) - 1;
    vec2 p = uv * MaskSize - 0.5;
    ivec2 c = ivec2(floor(p + 0.002));
    vec2 f = max(p - vec2(c), vec2(0.0));
    if (!isMarked(texelFetch(Sampler0, clamp(c, ivec2(0), last), 0).r)) return 0.0;
    if (max(f.x, f.y) < 0.004) {
        // the mask has the picture's own size: the pixels around this one say it all
        for (int i = 0; i < 9; i++) {
            if (i != 4 && !isMarked(texelFetch(Sampler0, clamp(c + ivec2(i % 3 - 1, i / 3 - 1), ivec2(0), last), 0).r)) return 0.0;
        }
        return 1.0;
    }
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

// How much more blue than red the picture is at a place; false where it shows no sky.
bool skyBlue(vec2 uv, out float blue) {
    if (any(lessThanEqual(uv, vec2(0.0))) || any(greaterThanEqual(uv, vec2(1.0)))) return false;
    if (!isMarked(texelFetch(Sampler0, ivec2(uv * MaskSize), 0).r)) return false;
    vec3 c = textureLod(Sampler1, uv, 0.0).rgb;
    blue = c.b - c.r;
    return true;
}

// How much of its blue the open sky keeps in the halo of the pack's own sun, by the distance from it: measured in iterationRP's pictures,
// at the lower end, so that open sky is not taken for cloud. Close to the sun nobody can tell the two, and there the light shines through.
float blueNearSun(vec3 d) {
    return 1.0 - 0.92 * exp(-acos(clamp(dot(d, SunAt), -1.0, 1.0)) / 0.42);
}

// How much more blue than red the open sky is at a height, as SunLook has it for this moment: one measure for the whole picture, so that
// it leaves no edges in a cloud.
float openBlue(float up) {
    vec4 noted = textureLod(Look, vec2(0.5, asin(clamp(up, 0.0, 1.0)) / (0.5 * PI)), 0.0);
    return noted.a < 0.05 ? 0.0 : 2.0 * noted.r / noted.a - 1.0;
}

// How far the pack's own sun stands in clouds, as SunLook has it for this moment. Close to it cloud and sky are equally white, so there
// the trail gives way as a whole, and the pack's sun behind its cloud is left alone.
float sunBehindCloud() {
    vec4 noted = texelFetch(Look, ivec2(2, 0), 0);
    return noted.r / max(noted.a, 1.0e-3);
}

// Under a shader pack its clouds are sky pixels too, so the mask cannot put the trail behind them, and what a cloud's colour is
// changes with the hour. But at one height the open sky is the bluest there is, and whatever covers a part of it takes that part of its
// blue: so much of a pixel is cloud, or the blurred rim of a hand or a hill. A thin veil does not hold the light back, and where there is
// hardly any blue to go by the trail is weaker.
float behindCloud(vec3 d, float pixel) {
    float here = 0.0;
    float found = 0.0;
    // places within 0.004 radians or two pixels, against the picture's grain
    vec2 soft = max(0.004, 2.0 * pixel) / (0.707 * pixel) / vec2(textureSize(Sampler1, 0));
    float reddest = 1.0;
    float blue;
    for (int i = 0; i < 5; i++) {
        vec2 out_ = i == 4 ? vec2(0.0) : vec2(i % 2 == 0 ? 0.707 : -0.707, i < 2 ? 0.707 : -0.707);
        if (skyBlue(texCoord + soft * out_, blue)) {
            here += blue;
            found += 1.0;
            reddest = min(reddest, blue);
        }
    }
    if (found == 0.0) return 1.0;
    float kept = blueNearSun(d);
    float open = openBlue(d.y);
    open = open > 0.0 ? open * kept : open;
    if (open - here / found > 0.02) {
        // something covers the sky: a closer look, and farther out for the cloud's own colour
        for (int i = 0; i < 8; i++) {
            float t = float(i) * TAU / 8.0;
            vec2 out_ = vec2(cos(t), sin(t));
            if (i % 2 == 0 && skyBlue(texCoord + soft * out_, blue)) {
                here += blue;
                found += 1.0;
                reddest = min(reddest, blue);
            }
            if (skyBlue(texCoord + 5.0 * soft * out_, blue)) reddest = min(reddest, blue);
        }
    }
    here /= found;
    open = max(open, here);
    // an evening's cloud is more red than blue, and half of it takes more than half of the blue
    float covered = clamp((open - here) / max(max(open, open - reddest), 0.12), 0.0, 1.0);
    float r = acos(clamp(dot(d, SunAt), -1.0, 1.0));
    // close round the sun it is its own yellow rim that takes the blue, and only sunBehindCloud tells
    float hidden = max(smoothstep(0.30, 0.88, covered) * smoothstep(0.05, 0.13, r),
            0.3 * smoothstep(0.3, 0.8, kept) * (1.0 - smoothstep(0.0, 0.08, open)));
    float near = 1.0 - smoothstep(0.15, 0.50, r);
    return near > 0.0 ? max(hidden, near * sunBehindCloud()) : hidden;
}

float wrapPi(float a) {
    return a - TAU * floor((a + PI) / TAU);
}

// The day ticks since noon when the sun stood at {@code angle}, the day ticks per radian there, and how those change per radian:
// vanilla's time of day, (2d + 0.5 - cos(pi d) / 2) / 3 of the day's phase d, runs slowest at noon.
vec3 passedAt(float angle) {
    float tod = fract(angle / TAU);
    float d = tod;
    for (int i = 0; i < 3; i++) {
        float f = (2.0 * d + 0.5 - 0.5 * cos(PI * d)) / 3.0 - tod;
        d = clamp(d - f * 3.0 / (2.0 + 0.5 * PI * sin(PI * d)), 0.0, 1.0);
    }
    float q = 2.0 + 0.5 * PI * sin(PI * d);
    return vec3(DAY * d, 36000.0 / (PI * q), -27000.0 * cos(PI * d) / (q * q * q));
}

// AccelerationSkyRules.seen
float seen(float since) {
    float day = exp(-DAY / Tail);
    float fading = (since >= 0.0 ? 1.0 - exp(-since / Tail) : day - exp(-(DAY + since) / Tail)) / (1.0 - day);
    return mix(fading, since / DAY, Even);
}

// How long, by its own measure, the eye has seen the middle of a body no farther than {@code c} radians from this pixel along the path.
float swept(vec3 passed, float c) {
    float since = mod(DayNow - passed.x + DAY / 4.0, DAY) - DAY / 4.0;
    float bend = 0.5 * c * c * passed.z;
    return seen(since + c * passed.y - bend) - seen(since - c * passed.y - bend);
}

vec3 lit(vec4 texel) {
    return texel.rgb * texel.a;
}

// vanilla's sun quad: 60 across at 100, u across the path, v along it
vec3 sunPicture(float psi, float across, float rho) {
    float now = wrapPi(psi - AngleNow);
    if (abs(now) >= atan(0.3)) return vec3(0.0);
    vec2 uv = vec2((100.0 * across / (rho * cos(now)) + 30.0) / 60.0, (100.0 * tan(now) + 30.0) / 60.0);
    return all(greaterThanEqual(uv, vec2(0.0))) && all(lessThan(uv, vec2(1.0))) ? lit(textureLod(Sun, uv, 0.0)) : vec3(0.0);
}

// vanilla's moon quad: 40 across at 100 opposite the sun, mirrored in u, in its phase's cell; the mean of all as the nights blur
vec3 moonPicture(float psi, float across, float rho) {
    float now = wrapPi(psi - PI - AngleNow);
    if (abs(now) >= atan(0.2)) return vec3(0.0);
    vec2 cell = vec2(1.0 - (100.0 * across / (rho * cos(now)) + 20.0) / 40.0, (20.0 - 100.0 * tan(now)) / 40.0);
    if (any(lessThan(cell, vec2(0.0))) || any(greaterThanEqual(cell, vec2(1.0)))) return vec3(0.0);
    vec3 phase = lit(textureLod(Moon, MoonCell + cell * vec2(0.25, 0.5), 0.0));
    return MoonMix > 0.0 ? mix(phase, lit(textureLod(MoonMean, cell, 0.0)), MoonMix) : phase;
}

// How near the horizon this pixel is, 1 to 0: the thick air there spreads a light wider.
float low = 0.0;

#define CORE_COLOUR vec3(1.0, 0.97, 0.90)
#define GLOW_COLOUR vec3(1.0, 0.72, 0.44)

// The round sun: about as wide as the bright middle of vanilla's, with a warm glow around it. More than 1 is more than white.
vec3 ownSun(float r) {
    float wide = r / (1.0 + 0.8 * low);
    float glow = (0.52 * exp(-wide / 0.042) + 0.18 * exp(-wide / 0.13)) * (1.0 + 0.8 * low) * (1.0 - smoothstep(0.12, WIDEST, r));
    return CORE_COLOUR * 2.8 * exp(-r * r / 0.0011) + GLOW_COLOUR * glow;
}

// The colour the pack gives its sun at a height (0 to 1 for the horizon to the zenith), its brightest channel as bright as its white, from
// SunLook's notes all around that height; where there are none, the way through the air gives it.
vec4 packColour(float height, vec3 air) {
    int rows = textureSize(Look, 0).y;
    vec4 sum = vec4(air, 1.0) * 0.05;
    // five looks two rows apart, each between two rows
    for (int i = -2; i <= 2; i++) {
        float off = float(2 * i) / 5.0;
        float share = 1.0 - off * off;
        sum += textureLod(Look, vec2(0.5 / 3.0, clamp(height + float(2 * i) / float(rows), 0.0, 1.0)), 0.0) * share * share * 2.0;
    }
    vec3 colour = sum.rgb / sum.a;
    float white = max(colour.r, max(colour.g, colour.b));
    return vec4(colour / max(white, 1.0e-3), white);
}

// A round light is a pile of discs, and of each the eye has seen what went over this pixel.
vec3 sunTrail(float psi, float h) {
    vec3 passed = passedAt(psi);
    vec3 sum = vec3(0.0);
    float width = 0.0;
    float inner = 0.0;
    vec3 here = ownSun(0.0);
    float middle = max(max(here.r, max(here.g, here.b)), 1.0e-3);
    for (int k = 1; k <= DISCS; k++) {
        float share = float(k) / float(DISCS);
        float outer = WIDEST * share * share;
        float next = float(k + 1) / float(DISCS);
        vec3 beyond = k < DISCS ? ownSun(0.5 * (outer + WIDEST * next * next)) : vec3(0.0);
        width += 2.0 * (outer - inner) * max(here.r, max(here.g, here.b)) / middle;
        if (outer > h) sum += (here - beyond) * swept(passed, sqrt(outer * outer - h * h));
        here = beyond;
        inner = outer;
    }
    return max(sum, vec3(0.0)) * pow(1.0 + Reach / max(width, 1.0e-3), SUN_POWER);
}

// The moon goes the same way half a turn behind, and all that is left of it is a cool share in the sun's light.
vec3 moonTrail(float psi, float h) {
    vec3 passed = passedAt(psi - PI);
    float sum = 0.0;
    for (int k = 1; k <= MOON_DISCS; k++) {
        float outer = 0.05 + 0.008 * float(k);
        if (outer > h) sum += swept(passed, sqrt(outer * outer - h * h)) / float(MOON_DISCS);
    }
    return MOON_SHARE * sum * pow(1.0 + Reach / 0.15, SUN_POWER);
}

// The time since a body passed, in day ticks, below 0 before it comes, and the share of an eye's time it stood there for each tick: once
// for the turn it is in and once for all before.
vec3 remembered(vec3 passed) {
    float since = mod(DayNow - passed.x + DAY / 4.0, DAY) - DAY / 4.0;
    float day = exp(-DAY / Tail);
    float fading = (1.0 - Even) * exp(-since / Tail) / (Tail * (1.0 - day));
    return vec3(since, fading * (1.0 - day), fading * day + Even / DAY);
}

// Over a pack's picture: the same trail from SunProfile's table, which has the sun's round light summed up beforehand. Its core is even
// and ends within a little, so that the trail keeps its width as it fades and ends round. A pack's own disc is small, and at first the
// trail is as narrow; {@code size} is how wide it is against the table's.
vec3 packTrail(float psi, float h, float size) {
    vec3 passed = passedAt(psi);
    vec3 time = remembered(passed);
    float gone = abs(time.x) < 3000.0 ? wrapPi(AngleNow - psi) : sign(time.x);
    vec2 place = sqrt(min(vec2(abs(gone), h) / (size * WIDEST), vec2(1.0)));
    vec2 texels = vec2(textureSize(Profile, 0));
    float row = (place.y * (texels.y - 1.0) + 0.5) / texels.y;
    vec4 sofar = textureLod(Profile, vec2(((0.5 + 0.5 * sign(gone) * place.x) * (texels.x - 1.0) + 0.5) / texels.x, row), 0.0);
    vec4 whole = textureLod(Profile, vec2(1.0 - 0.5 / texels.x, row), 0.0);
    vec4 light = (sofar * time.y + whole * time.z) * passed.y * size;
    // the table has the glow for three heights
    vec3 heights = vec3((1.0 - low) * (1.0 - 2.0 * low), 4.0 * low * (1.0 - low), low * (2.0 * low - 1.0));
    return (CORE_COLOUR * light.r + GLOW_COLOUR * max(dot(light.gba, heights), 0.0))
            * pow(1.0 + Reach / (size * dot(Widths, heights)), SUN_POWER);
}

// The moon's faint share there: its discs all at once, for nobody sees where in the sun's light it stands.
vec3 packMoon(float psi, float h) {
    vec3 passed = passedAt(psi - PI);
    vec3 time = remembered(passed);
    float wide = 0.0;
    for (int k = 1; k <= MOON_DISCS; k++) {
        float outer = 0.05 + 0.008 * float(k);
        wide += 2.0 * sqrt(max(outer * outer - h * h, 0.0)) / float(MOON_DISCS);
    }
    return MOON_SHARE * wide * passed.y * (time.y * smoothstep(-0.07, 0.07, time.x / passed.y) + time.z) * pow(1.0 + Reach / 0.15, SUN_POWER);
}

// What is left of a light after its way through the air, against one from straight above.
vec3 throughAir(float up) {
    return exp(-vec3(0.020, 0.050, 0.115) * (1.0 / (max(up, 0.0) + 0.06) - 1.0 / 1.06));
}

void main() {
    vec4 far = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    float pixel = length(fwidth(d));
    vec3 e1 = normalize(PathE1);
    vec3 e2 = normalize(PathE2);
    // the sky's turned frame: across the path, towards the sun at angle 0, and along its run
    float across = dot(d, normalize(cross(e2, e1)));
    float up = dot(d, e2);
    float ahead = dot(d, e1);
    float rho = length(vec2(up, ahead));
    if (abs(across) > 0.31 * rho) discard;
    // before anything is summed: under a pack most of the path can be hills
    float cover = coverage(texCoord);
    if (cover <= 0.0) discard;
    float psi = atan(ahead, up);
    float h = abs(asin(clamp(across, -1.0, 1.0)));

    vec3 trail = vec3(0.0);
    float white = 1.0;
    float shows = smoothstep(-0.015, 0.02, d.y);
    if (Round > 0.0 && shows > 0.0 && h < WIDEST) {
        vec3 air = throughAir(d.y);
        low = exp(-max(d.y, 0.0) / 0.12);
        vec3 light;
        if (UseBackdrop != 0) {
            light = packTrail(psi, h, mix(0.35, 1.25, Round)) + packMoon(psi, h);
            // the pack's colour only where there is any light to colour
            if (max(light.r, max(light.g, light.b)) < 1.0 / 512.0) discard;
            vec4 pack = packColour(asin(clamp(d.y, 0.0, 1.0)) / (0.5 * PI), air);
            air = pack.rgb;
            white = pack.a;
        }
        else {
            light = sunTrail(psi, h) + moonTrail(psi, h);
        }
        trail = (1.0 - exp(-light * air)) * shows * Round;
    }

    if (UseBackdrop == 0) {
        vec3 light = trail;
        if (Round < 1.0 && UsePictures != 0) light += (sunPicture(psi, across, rho) + moonPicture(psi, across, rho)) * (1.0 - Round);
        light *= Light * cover;
        if (max(light.r, max(light.g, light.b)) < 1.0 / 512.0) discard;
        fragColor = vec4(light, 1.0);
        return;
    }
    vec3 before = texture(Sampler1, texCoord).rgb;
    trail *= Light * cover;
    if (max(trail.r, max(trail.g, trail.b)) < 1.0 / 512.0) discard;
    trail *= 1.0 - behindCloud(d, pixel);
    // as white as the pack's own sun and no whiter, and never darker than the pack's picture
    fragColor = vec4(before + max(vec3(white) - before, vec3(0.0)) * trail, 1.0);
}
