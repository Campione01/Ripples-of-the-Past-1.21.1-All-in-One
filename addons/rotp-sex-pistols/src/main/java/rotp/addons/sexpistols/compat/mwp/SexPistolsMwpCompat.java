package rotp.addons.sexpistols.compat.mwp;

import rotp.addons.sexpistols.SexPistolsIds;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

public final class SexPistolsMwpCompat {
    private SexPistolsMwpCompat() {}

    public static void register() {
        MobStandTactics.register(SexPistolsIds.id(SexPistolsIds.SEX_PISTOLS_PATH), new SexPistolsMobTactic());
    }
}
