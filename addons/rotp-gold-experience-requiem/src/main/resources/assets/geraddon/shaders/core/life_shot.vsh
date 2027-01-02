#version 150

#moj_import <fog.glsl>

in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;
uniform vec3 Start;
uniform vec3 Across;
uniform vec3 Up;
uniform vec3 Axis;

out vec3 localPos;
out float vertexDistance;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vec3 fromStart = Position - Start;
    localPos = vec3(dot(fromStart, Across), dot(fromStart, Up), dot(fromStart, Axis));
    vertexDistance = fog_distance(Position, FogShape);
}
