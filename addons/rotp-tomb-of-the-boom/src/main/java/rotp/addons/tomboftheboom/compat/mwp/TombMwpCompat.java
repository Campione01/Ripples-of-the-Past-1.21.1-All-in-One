package rotp.addons.tomboftheboom.compat.mwp;

import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;

/** Loaded only when Stand-Bearing Creatures is installed. */
public final class TombMwpCompat {
    private TombMwpCompat() {}

    public static void register() {
        MobStandTactics.register(TombOfTheBoomAddon.STAND.getId(), new TombMobTactic());
    }
}
