package rotp.addons.d4c;

import javax.annotation.Nullable;

import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

public final class D4CStandType extends EntityStandType {
    public D4CStandType(
            StandStats stats,
            MovesetBuilder moveset,
            EntityType<? extends StandEntity> standEntityType,
            ResourceLocation id) {
        super(stats, moveset, standEntityType, id);
    }

    // corpse stamina factors apply to every Stand: D4CCorpseService

    @Override
    protected void playSummonShout(LivingEntity user) {
        if (user != null
                && !user.level().isClientSide()
                && !user.isShiftKeyDown()
                && user.hasEffect(D4CAddon.LOVE_TRAIN)) {
            JojoModUtil.sayVoiceLine(
                    user,
                    D4CAddon.VALENTINE_LOVE_TRAIN.get());
            return;
        }
        super.playSummonShout(user);
    }

    @Override
    public Holder<SoundEvent> getSummonSound(@Nullable LivingEntity user) {
        return user != null && user.hasEffect(D4CAddon.LOVE_TRAIN)
                ? D4CAddon.D4C_LOVE_TRAIN_SUMMON
                : super.getSummonSound(user);
    }
}
