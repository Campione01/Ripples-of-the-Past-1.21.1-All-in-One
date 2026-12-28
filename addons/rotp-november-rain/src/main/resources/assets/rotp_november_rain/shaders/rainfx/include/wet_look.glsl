// wet_look: the wet ground inside a zone, the curve a rain-aware pack puts on wet surfaces (WetLook mirrors it; the
// contract keeps the constants equal).

const float DARKEN = 0.179;
const float SAT_WET = 0.10;
const float GLOSS = 1.0;
const float HALF_LIFE_S = 1.0;

float patchFactor(float n) {
    return clamp(1.0 - n * 0.25, 0.0, 1.0) * 0.7 + 0.3;
}

float wetAmount(float zoneWet, float nUp, float patchF) {
    float porous = clamp(1.6 * zoneWet - 0.04, 0.0, 1.0);
    return porous * clamp(nUp * 0.5 + 0.5, 0.0, 1.0) * patchF;
}

float darkenFactor(float wet) {
    return 1.0 - DARKEN * wet;
}

float fresnel(float f0, float cosTheta) {
    return f0 + (1.0 - f0) * pow(1.0 - clamp(cosTheta, 0.0, 1.0), 5.0);
}
