package rotp.addons.softandwet;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.core.powersystem.standpower.StandPower;

import static rotp.addons.softandwet.SoftAndWetTuning.DEFAULT_PLUNDER_INDEX;
import static rotp.addons.softandwet.SoftAndWetTuning.PLUNDER_KIND_COUNT;

public final class SoftAndWetSelection {
    private static final PlunderKind[] KINDS = PlunderKind.values();

    private SoftAndWetSelection() {}

    public static boolean isUnlocked(int index, int resolve) {
        return index >= 0 && index < PLUNDER_KIND_COUNT && resolve >= KINDS[index].resolveLevel();
    }

    public static int selectedIndex(LivingEntity user) {
        int index = user.getData(SoftAndWetAddon.PLUNDER_SELECTION);
        StandPower power = StandPower.get(user);
        return power != null && isUnlocked(index, power.getHighestResolveLevel()) ? index : DEFAULT_PLUNDER_INDEX;
    }

    public static PlunderKind selectedKind(LivingEntity user) {
        return KINDS[selectedIndex(user)];
    }

    public static boolean pick(LivingEntity user, int index) {
        if (user.level().isClientSide() || !SoftAndWetAddon.hasSoftAndWet(user)) {
            return false;
        }
        StandPower power = StandPower.get(user);
        if (!isUnlocked(index, power.getHighestResolveLevel())) {
            return false;
        }
        user.setData(SoftAndWetAddon.PLUNDER_SELECTION, index);
        return true;
    }
}
