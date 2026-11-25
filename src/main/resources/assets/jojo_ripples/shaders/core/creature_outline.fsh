#version 150

// The owner's outline of his creatures: every pixel outside their silhouette (Sampler0's alpha) that has one of the
// silhouette's pixels within Radius whole pixels gets OutlineColor, so the edge stays hard and pixel-stepped.

uniform sampler2D Sampler0;
uniform vec2 TexelSize;
uniform float Radius;
uniform vec4 OutlineColor;

in vec2 texCoord0;

out vec4 fragColor;

const float INSIDE = 0.1;

void main() {
    if (texture(Sampler0, texCoord0).a > INSIDE) {
        discard;
    }
    int reach = int(Radius);
    float reachSqr = Radius * Radius + 0.5;
    for (int y = -reach; y <= reach; y++) {
        for (int x = -reach; x <= reach; x++) {
            if (float(x * x + y * y) > reachSqr) {
                continue;
            }
            if (texture(Sampler0, texCoord0 + vec2(float(x), float(y)) * TexelSize).a > INSIDE) {
                fragColor = OutlineColor;
                return;
            }
        }
    }
    discard;
}
