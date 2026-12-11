package rotp.addons.beachboy.compat.mwp;

import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

public final class BeachBoyMwpCompat {
    private BeachBoyMwpCompat() {}

    public static void register() {
        MobStandTactics.register(BeachBoyAddon.id("beach_boy"), new BeachBoyMobTactic());
    }
}
