#version 330 core
// One face of a body in its recorded pose, wider than it is by the margin in which its smoke frays and its edge glows.
#include "realfx_common.glsl"

in vec4 aCorner;  // camera-relative, how solid the body is
in vec4 aAlong;   // from this corner to the next one, how strong its edge is
in vec4 aUp;      // from this corner to the one before, a number of the body's own
in vec4 aFeet;    // the body's feet, camera-relative, its height

uniform float Margin;

out vec2 vAt;            // blocks from the corner along both sides
flat out vec2 vSize;
out vec3 vPlace;         // camera-relative
out vec3 vOnBody;        // from its feet, in its heights
flat out vec4 vBody;     // solid, edge, number, how much the face looks up

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    vSize = vec2(length(aAlong.xyz), length(aUp.xyz));
    vec3 along = aAlong.xyz / max(vSize.x, 1.0e-5);
    vec3 up = aUp.xyz / max(vSize.y, 1.0e-5);
    vAt = mix(vec2(-Margin), vSize + Margin, corner);
    vPlace = aCorner.xyz + along * vAt.x + up * vAt.y;
    vOnBody = (vPlace - aFeet.xyz) / max(aFeet.w, 0.1);
    vBody = vec4(aCorner.w, aAlong.w, aUp.w, abs(cross(along, up).y));
    gl_Position = ViewProj * vec4(vPlace, 1.0);
}
