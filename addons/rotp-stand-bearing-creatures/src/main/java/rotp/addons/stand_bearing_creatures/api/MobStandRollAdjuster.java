package rotp.addons.stand_bearing_creatures.api;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.type.StandType;

/** Registered with {@link MobStandRollAdjusters}: may replace the Stand a creature rolled. */
@FunctionalInterface
public interface MobStandRollAdjuster {
    /** The Stand this creature should get instead, or null to leave the roll alone. Asked once per roll. */
    @Nullable
    StandType adjust(MobStandRollQuery query);
}
