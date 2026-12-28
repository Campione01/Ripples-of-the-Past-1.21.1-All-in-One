#version 330 core
// Where a body once stood: black smoke in the shape it had, face by face, fraying upwards at its edges. The smoke is
// premultiplied into the VOLUME layer (Mode 0); the lavender edge goes into the SURFACE layer (Mode 1), which lies under
// the smoke, so that only what stands out beyond the body is seen of it.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"

uniform int Mode;
uniform float Clock;
uniform vec3 DeepVeil;
uniform vec3 MidVeil;
uniform vec3 Ink;
uniform vec3 LiteGlow;

const float SOFT = 0.10;

in vec2 vAt;
flat in vec2 vSize;
in vec3 vPlace;
in vec3 vOnBody;
flat in vec4 vBody;

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    float seen = clamp((sceneViewZ(px) - dot(vPlace, Fwd)) / SOFT + 1.0, 0.0, 1.0);
    if (seen <= 0.0) discard;
    vec2 q = abs(vAt - 0.5 * vSize) - 0.5 * vSize;
    float out_ = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0);
    // the smoke stands where the body stood and only curls upwards in place
    vec3 where = vOnBody * vec3(5.0, 3.2, 5.0) - vec3(0.0, Clock * 0.022, 0.0) + vBody.z;
    float n = fbm2(where);
    // its edge is soft over a texel or two; it frays a little more the higher it is, as smoke leaves upwards
    float torn = out_ + mix(0.07, 0.15, clamp(vOnBody.y, 0.0, 1.0)) * (n - 0.5);
    if (Mode == 0) {
        // the faces are laid over one another by their most, so that no seam shows where two overlap; and each is whole up
        // to its own edge, or its neighbour's would show as one. Down to the feet: nothing of the place shines through more
        float a = vBody.x * seen * (1.0 - smoothstep(0.0, 0.06, torn)) * (0.92 + 0.16 * n);
        // so solid it is to look; the frame is mixed in linear light, where dark over bright covers far less than that
        a = 1.0 - pow(1.0 - clamp(a, 0.0, 0.86), 2.2);
        if (a < 0.002) discard;
        float fold = smoothstep(0.50, 0.80, n);
        vec3 c = Ink * 0.30 + DeepVeil * (0.04 + 0.14 * vBody.w + 0.38 * fold);
        fragColor = vec4(a * c, a);
    } else if (Mode == 2) {
        // takes back (by the least) what the edges of the other faces shine through the smoke
        if (torn > 0.03) discard;
        fragColor = vec4(vec3(0.6 * smoothstep(-0.01, 0.03, torn)), 0.0);
    } else {
        float e = vBody.y * seen * exp(-max(torn, 0.0) / 0.035) * smoothstep(0.30, 0.66, n);
        if (e < 0.003) discard;
        fragColor = vec4(0.80 * e * LiteGlow, 0.0);
    }
}
