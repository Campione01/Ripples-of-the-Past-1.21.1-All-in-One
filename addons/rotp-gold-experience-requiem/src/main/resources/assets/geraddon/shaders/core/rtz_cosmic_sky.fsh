#version 150
// Return to Zero's cosmos in place of the sky, without a shader pack.
#moj_import <geraddon:rtz_cosmos.glsl>

uniform float Time;
uniform float Alpha;
uniform vec3 CameraLook;
uniform vec3 CameraUp;
uniform vec3 CameraRight;

in vec3 vLocalPos;
out vec4 fragColor;

void main() {
    vec3 localDir = normalize(vLocalPos);
    vec3 dir = normalize(
        CameraRight * localDir.x +
        CameraUp * localDir.y +
        CameraLook * (-localDir.z)
    );
    fragColor = vec4(GerRtzCosmosFading(GerRtzCosmosDisplay(dir, Time), clamp(Alpha, 0.0, 1.0)), 1.0);
}
