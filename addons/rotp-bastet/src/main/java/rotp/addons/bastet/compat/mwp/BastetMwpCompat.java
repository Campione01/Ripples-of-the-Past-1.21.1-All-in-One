package rotp.addons.bastet.compat.mwp;

import rotp.addons.bastet.BastetAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

public final class BastetMwpCompat {
    private BastetMwpCompat() {}

    public static void register() {
        MobStandTactics.register(BastetAddon.id("bastet"), new BastetMobTactic());
    }
}
