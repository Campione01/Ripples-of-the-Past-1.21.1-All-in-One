#version 330 core
// The rifts of Heaven (CANON-FX.md 3.7): an opening of pixel edges through which the realm's own background shows, by
// view direction as the end portal's sky does, with a one-texel rim. The atlas (Sampler0) gives the opening (A) and the
// edge distance (G, 32 a texel): an opening that is not fully open is shut from its edge inward, a texel step at a time.
// Vertex colour: R the sprite's greatest edge distance x 16, G 1 for a sheen blotch, B the sheen's strength, A how open.
// The background plane lies FloorY under the camera and the view's vertical is squeezed, so a ground crack seen from
// above meets the bright band of the star sea and not the realm's washed-out pole. UseDepth (under a shader pack, drawn
// after the pack's final image): only where the copy of the depth (Sampler4) shows nothing nearer, kept one render pixel
// off any nearer occluder.

uniform sampler2D Sampler0; // rift_mask.png
uniform sampler2D Sampler1; // sky_cube.png
uniform sampler2D Sampler2; // galaxy.png
uniform sampler2D Sampler3; // galaxy_wash.png
uniform sampler2D Sampler4; // R32F window depth before the pack's composites (UseDepth only)
uniform mat4 RiftProj;
uniform vec3 CameraRel;
uniform float FloorY;
uniform float Time;
uniform float YSqueeze;
uniform int UseDepth;
uniform vec2 ScreenSize;
uniform vec2 DepthScale;

in vec2 texCoord0;
in vec4 vertexColor;
in vec3 viewRel;
in float viewDepth;

out vec4 fragColor;

#moj_import <rotp_twoh:heaven_static.glsl>

const float SHEEN_GAIN = 2.2;
const float ATLAS = 256.0;

float distanceOf(float depth) {
    return RiftProj[3][2] / ((depth * 2.0 - 1.0) + RiftProj[2][2]);
}

// 1 where no texel of the copy within one render pixel holds anything nearer than this fragment
float inFront() {
    if (UseDepth == 0) return 1.0;
    ivec2 size = textureSize(Sampler4, 0);
    ivec2 last = ivec2(vec2(size) * DepthScale) - 1;
    ivec2 c = ivec2(floor(gl_FragCoord.xy / ScreenSize * DepthScale * vec2(size)));
    float tolerance = 0.05 + 0.005 * viewDepth;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            float d = texelFetch(Sampler4, clamp(c + ivec2(i, j), ivec2(0), last), 0).r;
            if (viewDepth > distanceOf(d) + tolerance) return 0.0;
        }
    }
    return 1.0;
}

void main() {
    vec4 m = texture(Sampler0, texCoord0);
    if (m.a < 0.5) discard;
    float edge = floor(m.g * 255.0 / 32.0 + 0.5);
    float deepest = floor(vertexColor.r * 255.0 / 16.0 + 0.5);
    float open = vertexColor.a;
    float shut = deepest * (1.0 - open);
    if (edge <= shut) discard;
    float cover = inFront();
    if (cover <= 0.0) discard;
    vec3 d = normalize(viewRel);
    vec3 squeezed = normalize(vec3(d.x, d.y * YSqueeze, d.z));
    vec3 col = heavenStatic(squeezed, CameraRel, 0.0, 0.0);
    if (edge <= floor(shut) + 1.0) {
        ivec2 texel = ivec2(floor(texCoord0 * ATLAS));
        col = hash2(texel.x, texel.y, 9) < 0.25 ? GOLD : LIGHT_PURPLE;
    }
    if (vertexColor.g > 0.5) {
        // screened over the ground (blend ONE, ONE_MINUS_SRC_COLOR): it can only brighten
        fragColor = vec4(clamp(col * SHEEN_GAIN, 0.0, 1.0) * vertexColor.b * cover, 1.0);
    } else {
        fragColor = vec4(clamp(col, 0.0, 1.0), cover);
    }
}
