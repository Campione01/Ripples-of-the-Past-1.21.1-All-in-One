#version 150

#moj_import <fog.glsl>

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
// x: radius of the front, y: half width of its band, z: fade, w: outer radius; all in blocks
uniform vec4 RewindWave;
// the landing, in the block-aligned ground frame of groundPos
uniform vec2 RewindCenter;

in float vertexDistance;
in vec2 groundPos;
in vec4 vertexColor;

out vec4 fragColor;

// light in quarter steps, so the pulse reads as pixels and never as a smooth gradient
float quarters(float light) {
    return floor(clamp(light, 0.0, 1.0) * 4.0 + 0.5) * 0.25;
}

float grain(vec2 pixel) {
    return fract(sin(dot(pixel, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    // one texel per 1/16 block, like the block textures under it
    vec2 pixel = floor(groundPos * 16.0);
    vec2 cell = floor(pixel / 16.0);
    vec2 inCell = pixel - cell * 16.0;
    float seam = inCell.x < 0.5 || inCell.y < 0.5 ? 1.0 : 0.0;

    float pixelDistance = length((pixel + 0.5) / 16.0 - RewindCenter);
    float cellDistance = length(cell + 0.5 - RewindCenter);
    float outer = clamp((RewindWave.w - pixelDistance) / 1.5, 0.0, 1.0);

    float front = max(1.0 - abs(pixelDistance - RewindWave.x) / RewindWave.y, 0.0);
    float trail = pixelDistance < RewindWave.x ? 0.25 : 0.0;
    float cellFront = max(1.0 - abs(cellDistance - RewindWave.x) / RewindWave.y, 0.0);

    float seamAlpha = seam * quarters(max(front, trail)) * 0.6;
    float fillAlpha = (1.0 - seam) * quarters(cellFront) * (grain(pixel) < 0.5 ? 0.12 : 0.2);
    float alpha = max(seamAlpha, fillAlpha) * outer * RewindWave.z * vertexColor.a
            * linear_fog_fade(vertexDistance, FogStart, FogEnd);
    if (alpha < 0.01) {
        discard;
    }
    fragColor = vec4(vertexColor.rgb, alpha) * ColorModulator;
}
