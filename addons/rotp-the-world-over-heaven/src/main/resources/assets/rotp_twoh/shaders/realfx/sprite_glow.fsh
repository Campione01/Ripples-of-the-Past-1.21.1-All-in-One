#version 330 core
// Glowing points and flakes into the emission layer (CANON-FX.md 12.3; realfx.sprite): a Gaussian core with a faint
// wide halo (faded out from 3 to 4 radii, inside the quad), or a flake's square; hidden where the scene is nearer,
// fading over the sprite's own size (a soft particle), so the ground cuts no straight edge through a flash's halo. Or a
// ball of lit dust, thinner toward its rim, whose light is summed along the ray as far as the scene lets it.
#include "realfx_common.glsl"

flat in vec4 vColor;
flat in vec4 vParams;
flat in vec2 vCentre;
flat in vec2 vTrail;
flat in float vRadius;
flat in float vZ;
flat in float vLit;
flat in float vSize;

out vec4 fragColor;

// the depth over which a glow fades into the scene, in its radii
const float GLOW_SOFT = 2.0;
// how much a ball's light counts before its middle against behind it: what it is round stays clear
const float BALL_BEFORE = 0.12;

// the light of a ball of radius 1 along a ray, from the ray's middle s far; h: half the way the ray has in the ball
float ballLight(float h, float s) {
    s = min(s, h);
    return 1.5 * (h * h * s - s * s * s / 3.0);
}

// d: the ray's distance from the ball's middle; nearer: how far before the middle the scene ends the ray (minus: behind it); in radii
float ball(vec2 d, float nearer) {
    float h2 = 1.0 - dot(d, d);
    if (h2 <= 0.0) return 0.0;
    float h = sqrt(h2);
    float behind = ballLight(h, max(-nearer, 0.0));
    float before = ballLight(h, h) - ballLight(h, max(nearer, 0.0));
    return h2 * (behind + BALL_BEFORE * before);
}

void main() {
    vec2 px = gl_FragCoord.xy;
    vec2 dxy = vec2(px.x - vCentre.x, vCentre.y - px.y);
    vec2 s = vec2(vTrail.x, -vTrail.y);
    float l2 = dot(s, s);
    if (l2 > 1.0e-6) {
        float k = clamp(dot(dxy, s) / l2, -1.0, 0.0);
        dxy -= k * s;
    }
    float further = sceneViewZ(px) - vZ;
    float vis = smoothstep(-GLOW_SOFT * vSize, 0.0, further);
    float g;
    if (vParams.x > 3.5) {
        g = ball(dxy / vRadius, -further / vSize);
        vis = 1.0;
    } else if (vParams.x < 2.5) {
        float r = length(dxy) / vRadius;
        g = exp(-(r * 2.2) * (r * 2.2)) + 0.12 / (1.0 + (r * 3.0) * (r * 3.0)) * (1.0 - smoothstep(3.0, 4.0, r));
    } else {
        float ca = cos(vParams.z);
        float sa = sin(vParams.z);
        vec2 uv = vec2(dxy.x * ca + dxy.y * sa, -dxy.x * sa + dxy.y * ca) / vRadius;
        g = 1.0 - smoothstep(0.75, 1.0, max(abs(uv.x), abs(uv.y) * 1.6));
    }
    vec3 e = vColor.rgb * g * vis;
    if (max(e.r, max(e.g, e.b)) <= 1.0e-5) discard;
    fragColor = vec4(e, 0.0);
}
