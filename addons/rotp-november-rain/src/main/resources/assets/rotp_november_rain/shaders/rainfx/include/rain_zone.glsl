// rain_zone: one zone's drops (streak and splash passes). Needs rain_common, rain_field and rain_hash.

uniform vec3 StandRel;      // the Stand's feet (a drop column: its floor), camera-relative
uniform vec2 StandFrac;     // the Stand's position within its block, for the field's cells
uniform float BodyYaw;      // degrees, as the model turns
uniform float Yaw;          // degrees, the shield's facing
uniform float Sink;         // the light_rain body sink, blocks (0 or below)
uniform float ZoneSize;     // the zone's width against a person-sized user's
uniform float BodySize;     // the size the Stand's body is drawn at
uniform int Shape;          // RainFxShape ordinal
uniform float Speed;        // the shape's speed
uniform float Intensity;    // the eased intensity
uniform float Fall;         // the zone's typical fall, which sets every drop's clock
uniform int Seed;
uniform int FieldIndex;     // the zone's square of the field texture
uniform int FieldFrom;      // its first cell's offset from the Stand's
uniform float DropTop;      // a drop column's start above its floor
uniform vec2 Slant;         // a drop column's sideways run per block above its floor (0, 0 when plumb)

// where a drop at an offset from the Stand starts and lands (above the Stand's feet), and on what
bool groundAt(vec2 d, out float top, out float floorY, out int kind) {
    if (Shape == SHAPE_DROP) {
        top = DropTop;
        floorY = 0.0;
        kind = KIND_SOLID;
        return true;
    }
    vec4 cell = cellAt(FieldIndex, FieldFrom, StandFrac, d);
    top = min(cell.x, undersideAt(BodyYaw, d, Sink, BodySize));
    floorY = cell.y;
    kind = int(cell.w + 0.5);
    return floorY < top;
}

// the horizontal axis across a vertical streak, facing the camera
vec3 sideAxis(vec3 p) {
    vec2 h = -p.xz;
    float len = length(h);
    if (len < 1.0e-5) return CamRight;
    h /= len;
    return vec3(-h.y, 0.0, h.x);
}
