#version 330 core
// Marks on the scene's surfaces (CANON-FX.md 12.3), one instance each: a quad over the screen image of the mark's
// bounding sphere; the fragment finds the surface under each pixel from the depth copy.
#include "realfx_common.glsl"

in vec4 aCentre;     // camera-relative centre, the bounding radius
in vec4 aKind;       // kind (0 glow, 1 embers, 2 scorch), height tolerance, noise offset, amount
in vec4 aG1;         // glow: rgb x intensity, radius; embers: rgb x intensity, outer radius
in vec4 aG2;         // glow: second Gaussian; embers and scorch: threshold, inner radius, raggedness, noise scale
in vec4 aG3;         // glow: third Gaussian; scorch: edge start, edge end, 0, 0

flat out vec4 vCentre;
flat out vec4 vKind;
flat out vec4 vG1;
flat out vec4 vG2;
flat out vec4 vG3;

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vCentre = aCentre;
    vKind = aKind;
    vG1 = aG1;
    vG2 = aG2;
    vG3 = aG3;
    vec3 c = aCentre.xyz;
    float r = aCentre.w;
    float d = length(c);
    if (d <= r * 1.02) {
        gl_Position = vec4(corner, 0.0, 1.0);
        return;
    }
    float rr = r * d / sqrt(d * d - r * r);
    vec3 right = normalize(cross(c, vec3(1.0e-4, 1.0, 0.0)));
    vec3 up = normalize(cross(right, c));
    gl_Position = ViewProj * vec4(c + (right * corner.x + up * corner.y) * rr, 1.0);
}
