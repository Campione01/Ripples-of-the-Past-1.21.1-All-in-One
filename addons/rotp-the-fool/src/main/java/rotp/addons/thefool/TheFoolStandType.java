package rotp.addons.thefool;

import java.util.function.Consumer;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.thefool.sand.SandData;
import rotp.addons.thefool.sand.SandManager;
import rotp.addons.thefool.sand.SandPrisons;
import rotp.addons.thefool.sand.SandUtil;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The Fool cannot exist without sand: it is summoned from 50 units and crumbles when none is left. */
public class TheFoolStandType extends EntityStandType {
    public TheFoolStandType(StandStats stats, MovesetBuilder moveset, EntityType<? extends StandEntity> entityType, ResourceLocation id) {
        super(stats, moveset, entityType, id);
    }

    private static int summonCost() {
        return TheFoolConfig.COMMON.costSummon.get();
    }

    @Override
    public boolean summon(LivingEntity user, StandPower standPower, Consumer<StandEntity> beforeTheSummon, boolean addToWorld) {
        if (!user.level().isClientSide() && !SandManager.canAfford(user, summonCost())) {
            notifyNoSand(user);
            return false;
        }
        return super.summon(user, standPower, beforeTheSummon, addToWorld);
    }

    /**
     * The donor paid as the body was about to join the level. Here the 50 units are asked for before and taken once the body
     * is really in the level, so a refused join costs nothing; a Stand promoted from its arms is the same entity and pays nothing.
     */
    @Override
    public void finalizeStandSummonFromAction(LivingEntity user, StandPower standPower, StandEntity standEntity, boolean addToWorld) {
        if (user.level().isClientSide() || standEntity.isAddedToLevel() || !addToWorld) {
            super.finalizeStandSummonFromAction(user, standPower, standEntity, addToWorld);
            return;
        }
        if (!SandManager.canAfford(user, summonCost())) {
            notifyNoSand(user);
            super.finalizeStandSummonFromAction(user, standPower, standEntity, false);
            return;
        }
        super.finalizeStandSummonFromAction(user, standPower, standEntity, true);
        if (standEntity.isAddedToLevel() && !standEntity.isRemoved() && !SandManager.consume(user, summonCost())) {
            notifyNoSand(user);
            forceUnsummon(user, standPower);
        }
    }

    /**
     * The donor cleared glide and armor and released its user's prisons on every unsummon. Glide and armor still end with the
     * body; a prison set going outlives an ordinary recall (the owner's rule that a recall stops nothing already set going)
     * and is released when the Fool is taken away otherwise: no sand left, a lost or changed Stand, a failed summon.
     */
    @Override
    public void forceUnsummon(LivingEntity user, StandPower standPower) {
        if (!user.level().isClientSide()) {
            SandData.clearActiveStates(user);
            if (!standPower.isUnsummonedByItsUser() && user.level() instanceof ServerLevel level) {
                SandPrisons.get(level).releaseAllOf(level, user.getUUID());
            }
        }
        super.forceUnsummon(user, standPower);
    }

    public static void notifyNoSand(LivingEntity user) {
        if (user instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable(SandUtil.MSG_NO_SAND), true);
        }
    }
}
