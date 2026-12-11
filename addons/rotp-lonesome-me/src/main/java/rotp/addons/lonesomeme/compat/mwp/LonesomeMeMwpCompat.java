package rotp.addons.lonesomeme.compat.mwp;

import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

public final class LonesomeMeMwpCompat {
    private LonesomeMeMwpCompat() {}

    public static void register() {
        MobStandTactics.register(LonesomeMeAddon.id("oh_lonesome_me"), new LonesomeMeMobTactic());
    }
}
