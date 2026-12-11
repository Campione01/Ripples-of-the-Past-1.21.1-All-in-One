package rotp.addons.softandwet.plunder;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

import com.mojang.serialization.Codec;

public enum PlunderKind {
    SIGHT(0, 2, PLUNDER_SIGHT_SPEED),
    FRICTION(1, 2, PLUNDER_FRICTION_SPEED),
    SOUND(2, 0, PLUNDER_SOUND_SPEED),
    ITEMS(3, 0, PLUNDER_ITEMS_SPEED),
    MOISTURE(4, 0, PLUNDER_MOISTURE_SPEED),
    OXYGEN(5, 1, PLUNDER_OXYGEN_SPEED),
    HEAT(6, 3, PLUNDER_HEAT_SPEED),
    GAS(7, 3, PLUNDER_GAS_SPEED);

    private static final PlunderKind[] KINDS = values();
    public static final Codec<PlunderKind> CODEC = Codec.intRange(0, KINDS.length - 1)
            .xmap(PlunderKind::byId, PlunderKind::id);

    private final int id;
    private final int resolveLevel;
    private final double speed;

    PlunderKind(int id, int resolveLevel, double speed) {
        this.id = id;
        this.resolveLevel = resolveLevel;
        this.speed = speed;
    }

    public int id() {
        return id;
    }

    public int resolveLevel() {
        return resolveLevel;
    }

    public double speed() {
        return speed;
    }

    public static PlunderKind byId(int id) {
        return id >= 0 && id < KINDS.length ? KINDS[id] : SOUND;
    }
}
