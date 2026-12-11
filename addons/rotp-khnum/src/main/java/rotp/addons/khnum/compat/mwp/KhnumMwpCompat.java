package rotp.addons.khnum.compat.mwp;

import rotp.addons.khnum.KhnumAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

public final class KhnumMwpCompat {
    private KhnumMwpCompat() {}

    public static void register() {
        MobStandTactics.register(KhnumAddon.id("khnum"), new KhnumMobTactic());
    }
}
