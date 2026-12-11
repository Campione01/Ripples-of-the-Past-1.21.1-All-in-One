package rotp.addons.bdth.compat.mwp;

import rotp.addons.bdth.BdthAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

public final class BdthMwpCompat {
    private BdthMwpCompat() {}

    public static void register() {
        MobStandTactics.register(BdthAddon.id("burning_down_the_house"), new BdthMobTactic());
    }
}
