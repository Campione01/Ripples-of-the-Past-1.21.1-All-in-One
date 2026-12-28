#version 150

// The owner's outline of his creatures looks like the game's own around a glowing being: this computes, for one flat
// colour, what its chain (entity_sobel, entity_outline_box_blur across and down, blit, blit_screen) puts on the screen
// for the silhouette in Sampler0's alpha: a thin line of the colour that darkens towards its outer pixels.

uniform sampler2D Sampler0;
uniform vec2 TexelSize;
uniform vec4 OutlineColor;

in vec2 texCoord0;

out vec4 fragColor;

const float INSIDE = 0.1;

float covered(int x, int y) {
    return texture(Sampler0, texCoord0 + vec2(float(x), float(y)) * TexelSize).a > INSIDE ? 1.0 : 0.0;
}

// x: how much of the colour, y: alpha
vec2 edge(int x, int y) {
    float center = covered(x, y);
    float around = covered(x - 1, y) + covered(x + 1, y) + covered(x, y - 1) + covered(x, y + 1);
    float alpha = min(abs(4.0 * center - around), 1.0);
    return vec2((center + around) * 0.2 * alpha, alpha);
}

vec2 blurred(vec2 sum) {
    return vec2(sum.x * 0.2, min(sum.y * 0.5, 1.0));
}

void main() {
    vec2 down = vec2(0.0);
    for (int y = -2; y <= 2; y++) {
        vec2 across = vec2(0.0);
        for (int x = -2; x <= 2; x++) {
            across += edge(x, y);
        }
        down += blurred(across);
    }
    vec2 line = blurred(down);
    if (line.y <= 0.0) {
        discard;
    }
    fragColor = vec4(OutlineColor.rgb * line.x * line.y, line.y * line.y);
}
