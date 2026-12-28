package rotp.addons.chocolatedisco;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandPower;

/** The bracer and projected field read the same tracking snapshot. */
public final class DiscoView {
    private DiscoView() {}

    @Nullable
    public static DiscoGrid grid(LivingEntity user) {
        for (int slot = 0; slot <= StandSlots.extraSlots(user); slot++) {
            var grid = grid(StandSlots.power(user, slot));
            if (grid != null) return grid;
        }
        return null;
    }

    @Nullable
    private static DiscoGrid grid(@Nullable StandPower power) {
        if (power == null || !power.isSummoned() || power.getPowerType() != ChocolateDiscoAddon.CHOCOLATE_DISCO.get()) {
            return null;
        }
        return power.userStandEffects.getEffectOfType(ChocolateDiscoAddon.GRID.get()).orElse(null);
    }
}
