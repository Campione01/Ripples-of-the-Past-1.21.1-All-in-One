#version 330 core

// The four sides of the border round a running Return to Zero, two triangles each, with no vertex buffer. Drawn from within only.
uniform mat4 ViewProj;  // from the camera, in blocks, to clip space
uniform float Side;     // its length in blocks
uniform vec2 Corner;    // the border's lowest x and z, from the camera
uniform float Bottom;   // from the camera
uniform float Top;

out vec3 fromCamera;
out float along;        // the side, in blocks
flat out int side;

const vec2 CORNERS[4] = vec2[4](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));
const vec2 PLACES[6] = vec2[6](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));

void main() {
    side = gl_VertexID / 6;
    vec2 place = PLACES[gl_VertexID % 6];
    vec2 level = Corner + Side * mix(CORNERS[side], CORNERS[(side + 1) % 4], place.x);
    fromCamera = vec3(level.x, mix(Bottom, Top, place.y), level.y);
    along = Side * place.x;
    gl_Position = ViewProj * vec4(fromCamera, 1.0);
}
