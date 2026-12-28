// rain_field: the Stand's underside and the zone's cell field. The constants mirror NovemberRainZones and
// ZoneRainField (the contract keeps them equal). Field texel (each zone's square of cells, side by side): roof and floor
// above the Stand's feet, the rain's weight, the landing kind (0 water, 1 hot, 2 solid, 3 none).

uniform sampler2D Field;
uniform int FieldStride;    // texels from one zone's square to the next's

const float MODEL_UNIT = 0.068359375;
const float UNDERSIDE = 52.5;
const vec2 CONE_TIERS[5] = vec2[5](vec2(1.0, 42.5), vec2(3.0, 44.5), vec2(4.0, 46.5), vec2(4.5, 48.5), vec2(5.5, 50.5));
const int KIND_WATER = 0;
const int KIND_SOLID = 2;

// the underside's height above the Stand's feet over an offset from its centre (blocks), the whole body drawn at
// bodySize, the body sink (blocks) added
float undersideAt(float bodyYawDeg, vec2 d, float sink, float bodySize) {
    float yaw = radians(bodyYawDeg);
    float c = cos(yaw);
    float s = sin(yaw);
    float lx = d.x * c + d.y * s;
    float lz = d.y * c - d.x * s;
    float reach = max(abs(lx), abs(lz)) / (MODEL_UNIT * bodySize);
    for (int i = 0; i < 5; i++) {
        if (reach <= CONE_TIERS[i].x) return CONE_TIERS[i].y * MODEL_UNIT * bodySize + sink;
    }
    return UNDERSIDE * MODEL_UNIT * bodySize + sink;
}

// the cell under an offset from the Stand: x roof, y floor, z weight, w kind; outside the field nothing lands. The
// zone's first cell lies fieldFrom cells from the Stand's, and ZoneRainField.size counts the rest from it.
vec4 cellAt(int zone, int fieldFrom, vec2 standFrac, vec2 d) {
    ivec2 c = ivec2(floor(standFrac + d)) - ivec2(fieldFrom);
    int cells = 2 - 2 * fieldFrom;
    if (c.x < 0 || c.y < 0 || c.x >= cells || c.y >= cells) return vec4(-1.0e9, 1.0e9, 0.0, 3.0);
    return texelFetch(Field, ivec2(zone * FieldStride + c.x, c.y), 0);
}
