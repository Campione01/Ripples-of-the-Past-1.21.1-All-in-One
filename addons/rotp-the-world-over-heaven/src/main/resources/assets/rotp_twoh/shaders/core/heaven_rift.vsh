#version 330 core
// The rifts of Heaven (CANON-FX.md 3.7): world quads given camera-relative; the fragment needs the view ray (the
// position itself) and the view depth for the depth-copy test under a shader pack.

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 RiftView;
uniform mat4 RiftProj;

out vec2 texCoord0;
out vec4 vertexColor;
out vec3 viewRel;
out float viewDepth;

void main() {
    vec4 p = RiftView * vec4(Position, 1.0);
    gl_Position = RiftProj * p;
    texCoord0 = UV0;
    vertexColor = Color;
    viewRel = Position;
    viewDepth = -p.z;
}
