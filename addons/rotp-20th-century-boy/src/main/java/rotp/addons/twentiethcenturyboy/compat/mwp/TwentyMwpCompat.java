package rotp.addons.twentiethcenturyboy.compat.mwp;

import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;
import rotp.core.api.creature.MobStandAI;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

public final class TwentyMwpCompat {
    private TwentyMwpCompat() {}

    public static void register() {
        MobStandTactics.register(TwentiethCenturyBoyAddon.id("twenty_century_boy"), new GroundingTactic());
    }

    public static StandTypePersistentData newData(StandType stand) {
        return new GuardPlan(stand);
    }

    public static boolean shouldSummon(Mob mob, StandPower power) {
        return !(power.getCurTypeData() instanceof GuardPlan plan) || plan.requesting
                || !MobPowerUtil.isEligibleMob(mob) || MobStandAI.target(mob) == null;
    }
}
