// The light of the place a sword is in, for the whole of it.
uniform sampler2D LightMap;  // the game's own: block light from left to right, sky light upward
uniform vec2 LightLevels;    // block and sky, 0 to 15
uniform float LitByPicture;  // 1 over a shader pack's finished picture, whose own light nobody can ask for
uniform sampler2D Round;     // a single texel, the mean of the picture round the sword
uniform vec2 Fog;            // where it begins and where nothing is seen any more, in blocks
uniform float Opacity;       // of the sword itself, 1 for one that is not seen through

flat out vec3 placeLight;
flat out float shown;

const vec3 LUMA = vec3(.30, .59, .11);
// Grass and sky by day come to a mean of 0.6 or so, which counts as full light.
const float FULL_BY_MEAN = 1.6;

void lightOfPlace(float blocks) {
    vec3 light = texelFetch(LightMap, ivec2(LightLevels), 0).rgb;
    if (LitByPicture > .5) {
        float mean = dot(texelFetch(Round, ivec2(0), 0).rgb, LUMA) * FULL_BY_MEAN;
        light *= min(1., mean / max(dot(light, LUMA), .001));
    }
    placeLight = max(light, vec3(.0001));
    shown = Opacity * (1. - smoothstep(Fog.x, max(Fog.y, Fog.x + .01), blocks));
}
