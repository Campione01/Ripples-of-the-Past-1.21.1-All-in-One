#version 330 core

// The mean of a part of the picture, for a target of one texel. Read in place: to copy that part first takes the card four times as long.
uniform sampler2D Picture;
uniform vec4 Box;  // where the part begins and how far it reaches, as shares of the picture

out vec4 fragColor;

const int PLACES = 64;  // to each side

void main() {
    vec3 sum = vec3(0.);
    for (int y = 0; y < PLACES; y++) {
        for (int x = 0; x < PLACES; x++) {
            sum += textureLod(Picture, Box.xy + Box.zw * (vec2(x, y) + .5) / float(PLACES), 0.).rgb;
        }
    }
    fragColor = vec4(sum / float(PLACES * PLACES), 1.);
}
