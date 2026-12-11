package rotp.addons.aquanecklace.compat.mwp;

import rotp.addons.aquanecklace.AquaNecklaceAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

public final class AquaNecklaceMwpCompat {
    private AquaNecklaceMwpCompat() {}

    public static void register() {
        MobStandTactics.register(AquaNecklaceAddon.id("aqua_necklace"), new AquaNecklaceMobTactic());
    }
}
