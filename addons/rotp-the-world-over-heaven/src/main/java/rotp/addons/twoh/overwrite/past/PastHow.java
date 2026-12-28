package rotp.addons.twoh.overwrite.past;

import java.util.Locale;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.damagesource.DamageSource;
import rotp.addons.twoh.overwrite.taken.HitKind;

/** How a being lost health, for the sentence that tells it. */
public enum PastHow implements StringRepresentable {
    BLOW, SHOT, BLAST, FIRE, FROST, LIGHTNING, FALL, IMPACT, THORNS, DROWNING, SUFFOCATION, HUNGER, MAGIC, OTHER;

    private final String name = name().toLowerCase(Locale.ROOT);

    static PastHow of(DamageSource source) {
        return switch (HitKind.of(source)) {
            case BLOW, STAND -> BLOW;
            case ARROW, SHOT -> SHOT;
            case BLAST -> BLAST;
            case FIRE -> FIRE;
            case FROST -> FROST;
            case LIGHTNING -> LIGHTNING;
            case FALL -> FALL;
            case IMPACT -> IMPACT;
            case THORNS -> THORNS;
            case DROWNING -> DROWNING;
            case SUFFOCATION -> SUFFOCATION;
            case HUNGER -> HUNGER;
            case MAGIC, EFFECT -> MAGIC;
            case OTHER -> OTHER;
        };
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
