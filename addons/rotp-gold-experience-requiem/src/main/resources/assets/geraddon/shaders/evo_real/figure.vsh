#version 330 core

// Gold Experience's plates (Under = 0: each in its part's space, moved by its plate) and what stands under them (Under = 1:
// each in its bone's space).

in vec3 Position;
in vec3 Normal;
in vec2 Uv;
in vec3 Ids;

uniform mat4 ViewProj;
uniform int Under;
// three rows for each plate or bone, from its space to the eye's
uniform vec4 Pose[144];
// for each plate: ticks since it let go, how far it has lifted, what is left of it, 1 for one of the head's
uniform vec4 Plates[40];

out vec2 texel;
out vec3 normal;
out vec3 at;
out vec3 own;
flat out int side;
flat out float reach;
flat out vec4 plate;

void main() {
    int i = int(Ids.x + 0.5);
    plate = Plates[Under == 1 ? int(Ids.y + 0.5) : i];
    vec4 p = vec4(Position, 1.0);
    vec4 n = vec4(Normal, 0.0);
    at = vec3(dot(Pose[i * 3], p), dot(Pose[i * 3 + 1], p), dot(Pose[i * 3 + 2], p));
    normal = vec3(dot(Pose[i * 3], n), dot(Pose[i * 3 + 1], n), dot(Pose[i * 3 + 2], n));
    own = Position * 16.0 + float(i) * 7.0;
    texel = Uv;
    side = Under == 1 ? 3 : int(Ids.y + 0.5);
    reach = Ids.z;
    gl_Position = ViewProj * vec4(at, 1.0);
    if (Under == 1) {
        // what is larger than the plate over it does not come through before that one has gone: it loses against every plate
        float back = 0.22 * smoothstep(2.0, 0.0, plate.x);
        vec4 deeper = ViewProj * vec4(at + normalize(at) * back, 1.0);
        gl_Position.z = deeper.z / deeper.w * gl_Position.w;
    }
}
