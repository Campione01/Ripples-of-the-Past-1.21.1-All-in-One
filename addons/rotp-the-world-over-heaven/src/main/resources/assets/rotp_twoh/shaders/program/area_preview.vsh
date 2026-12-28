#version 150

// A block of the preview of a noted place (PreviewPass), counted from the place's centre.

uniform mat4 ModelView;
uniform mat4 Projection;
uniform vec3 Origin;
uniform int FogShape;
uniform sampler2D Light;

in vec3 Position;
in vec2 UV;
in vec4 Colour;
// block light, sky light (0 to 240 as the game packs them) and the look (PreviewMesh)
in vec4 Facts;

out vec2 uv;
out vec3 tint;
out vec3 light;
out vec3 skyLight;
out float away;
flat out int look;

// what is laid over a block that is there lies in front of it by this part of its distance
const float PULL = 1.0 - 1.0 / 4096.0;

void main() {
    look = int(Facts.z + 0.5);
    vec3 seen = Position + Origin;
    gl_Position = Projection * ModelView * vec4((look & 7) >= 2 ? seen * PULL : seen, 1.0);
    uv = UV;
    tint = Colour.rgb;
    vec2 lit = clamp(Facts.xy / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0));
    light = texture(Light, lit).rgb;
    skyLight = texture(Light, vec2(0.5 / 16.0, lit.y)).rgb;
    away = FogShape == 0 ? length(seen) : max(length(seen.xz), abs(seen.y));
}
