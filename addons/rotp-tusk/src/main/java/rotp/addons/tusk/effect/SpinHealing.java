package rotp.addons.tusk.effect;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.core.api.healing.CrazyDiamondRestoreExtension;
import rotp.core.api.healing.CrazyDiamondRestoreExtensions;
import rotp.core.api.healing.GoldExperienceHealKind;
import rotp.core.api.healing.GoldExperienceLivingHealContext;
import rotp.core.api.healing.GoldExperienceLivingHealExtension;
import rotp.core.api.healing.GoldExperienceLivingHealExtensions;
import rotp.core.api.healing.LivingRestoreContext;
import rotp.core.api.healing.RestoreAugmentation;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;

/** Infinite Rotation ends by Crazy Diamond's heal of somebody else and by Gold Experience's of oneself or another. */
public final class SpinHealing implements CrazyDiamondRestoreExtension, GoldExperienceLivingHealExtension {
    /** As long as Crazy Diamond needs for one step of a Rokakaka's stone. */
    private static final int RESTORE_TICKS = 10;
    private static final RestoreAugmentation RESTORING = new RestoreAugmentation(true, true, 0);

    private SpinHealing() {}

    public static void register() {
        var healing = new SpinHealing();
        var owner = TuskAddon.id("infinite_spin");
        CrazyDiamondRestoreExtensions.register(owner, healing);
        GoldExperienceLivingHealExtensions.register(owner, healing);
    }

    @Override
    public RestoreAugmentation afterLivingRestoreAttempt(LivingRestoreContext context) {
        LivingEntity victim = StandUtil.getStandUser(context.target());
        if (victim == context.healer() || victim.level().isClientSide() || !victim.isAlive()) {
            return RestoreAugmentation.none();
        }
        CompoundTag data = InfiniteSpinState.find(victim);
        if (data == null) {
            return RestoreAugmentation.none();
        }
        int ticks = data.getInt(InfiniteSpinState.RESTORED_TICKS) + 1;
        data.putInt(InfiniteSpinState.RESTORED_TICKS, ticks);
        if (ticks >= RESTORE_TICKS) {
            InfiniteSpinEffect.clear(victim);
        }
        return RESTORING;
    }

    // Gold Experience Requiem's healing leaves the rotation alone.
    @Override
    public boolean hasHealableCondition(LivingEntity target, LivingEntity healer) {
        StandPower power = StandPower.get(healer);
        return power != null && power.getPowerType() == ModStands.GOLD_EXPERIENCE.get() && InfiniteSpinEffect.active(target);
    }

    @Override
    public void afterLivingHeal(GoldExperienceLivingHealContext context) {
        if (context.kind() != GoldExperienceHealKind.BODY_TISSUE && hasHealableCondition(context.target(), context.healer())) {
            InfiniteSpinEffect.clear(context.target());
        }
    }
}
