#version 330 core
// The black hole's copies (BLACKHOLE-FX.md 6.3): Mode 0 the frame, decoded to linear light for the lens and its mip
// levels; Mode 1 a depth texture's raw values; Mode 2 the depth of field's focus, the distance at the centre of the
// view eased toward the way the pack eases its own (or the pack's fixed focal distance).

uniform int Mode;
uniform vec2 DepthScale;    // the part of the depth copy a pack's upscaler filled
uniform mat4 InvProj;       // mode 2: clip to view space
uniform float Blend;        // mode 2: how far to move toward this frame's focus
uniform float FixedFocus;   // mode 2: above 0, the focal distance itself

uniform sampler2D Sampler0; // the source (mode 2: depth copy B)
uniform sampler2D Sampler1; // mode 2: the focus of the frame before, 1 x 1

out vec4 fragColor;

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    if (Mode == 0) {
        fragColor = vec4(pow(max(texelFetch(Sampler0, p, 0).rgb, vec3(0.0)), vec3(2.2)), 1.0);
        return;
    }
    if (Mode == 1) {
        fragColor = vec4(texelFetch(Sampler0, p, 0).r, 0.0, 0.0, 1.0);
        return;
    }
    float z = texture(Sampler0, vec2(0.5) * DepthScale).r;
    float dist = 1.0e4;
    if (z < 1.0) {
        vec4 v = InvProj * vec4(0.0, 0.0, z * 2.0 - 1.0, 1.0);
        dist = max(length(v.xyz / v.w), 0.3);
    }
    float target = FixedFocus > 0.0 ? FixedFocus : dist;
    float prev = texelFetch(Sampler1, ivec2(0), 0).r;
    fragColor = vec4(prev <= 0.0 ? target : mix(prev, target, Blend), 0.0, 0.0, 1.0);
}
