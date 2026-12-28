#version 330 core
// The stars' trails as the sky races (PFB-17, StarTrails), as in a long exposure: each star draws an arc behind it round the axis the sky
// turns about, which fades as an eye forgets and closes to a circle. Stars holds the brightest ones by their place along that axis:
// a row is a belt of the sky, all belts are equally large, and what crosses this pixel lies in its own belt or the next ones.
// Each texel: the star's angle at noon, its place along the axis, how bright it is, its colour (24 bits and one more; 0 is no star).

uniform sampler2D Stars;
uniform mat4 InvViewProj;
uniform float AngleNow;
uniform float Reach;     // how far back a trail is seen, in radians
uniform float Even;      // how far the days run into one another
uniform float Light;
uniform float Glare;     // how far the sun has become a ring

in vec2 texCoord;
out vec4 fragColor;

#define TAU 6.28318531
#define HALF_WIDTH 0.0016

void main() {
    vec4 far = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    float pixel = length(fwidth(d));
    if (d.y < -0.02) discard;
    float belt = sqrt(max(1.0 - d.z * d.z, 4.0e-4));
    float here = atan(-d.x, d.y);
    float width = max(HALF_WIDTH, 0.6 * pixel);
    ivec2 size = textureSize(Stars, 0);
    int row = int((d.z * 0.5 + 0.5) * float(size.y));
    // a circle's mean, so that a trail that closes stays as bright as it was all round
    float mean = Reach / TAU * (1.0 - exp(-TAU / Reach));
    vec3 light = vec3(0.0);
    for (int j = max(row - 1, 0); j <= min(row + 1, size.y - 1); j++) {
        for (int i = 0; i < size.x; i++) {
            vec4 star = texelFetch(Stars, ivec2(i, j), 0);
            if (star.a <= 0.0) break;
            float beside = (d.z - star.y) / belt / width;
            if (abs(beside) > 2.5) continue;
            float behind = mod(star.x + AngleNow - here, TAU);
            float seen = mix(exp(-behind / Reach) * smoothstep(0.0, 0.004, behind), mean, Even);
            int colour = int(star.a) - 1;
            light += star.z * seen * exp(-beside * beside) * vec3(colour >> 16 & 255, colour >> 8 & 255, colour & 255) / 255.0;
        }
    }
    // none are seen in the sun's glow, nor through the thick air over the horizon
    light *= Light * min(1.0, HALF_WIDTH / width * 1.5) * smoothstep(0.0, 0.30, d.y) * mix(1.0, smoothstep(0.10, 0.45, abs(d.z)), Glare);
    if (max(light.r, max(light.g, light.b)) < 1.0 / 512.0) discard;
    fragColor = vec4(light, 1.0);
}
