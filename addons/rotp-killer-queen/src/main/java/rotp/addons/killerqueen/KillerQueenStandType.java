package rotp.addons.killerqueen;

import java.util.function.Consumer;

import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

import rotp.addons.killerqueen.btd.BitesTheDustService;
import rotp.addons.killerqueen.state.KillerQueenStateService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

public class KillerQueenStandType extends EntityStandType {
    // Kept for data-driven Stands that use Killer Queen as their base.
    public KillerQueenStandType(
            StandStats stats,
            MovesetBuilder moveset,
            ResourceLocation id) {
        super(stats, moveset, id);
    }

    public KillerQueenStandType(
            StandStats stats,
            MovesetBuilder moveset,
            EntityType<? extends StandEntity> entityType,
            ResourceLocation id) {
        super(stats, moveset, entityType, id);
    }

    // DESIGN 3.11: no summon while Killer Queen is lodged in a Bites the Dust host
    @Override
    public void onUserSummonCommand(LivingEntity user, StandPower standPower) {
        if (BitesTheDustService.hasLodgedHost(user)
                || (!standPower.isSummoned() && BitesTheDustService.isLodged(user))) {
            return;
        }
        super.onUserSummonCommand(user, standPower);
    }

    @Override
    public boolean summon(LivingEntity user, StandPower standPower,
            Consumer<StandEntity> beforeTheSummon, boolean addToWorld) {
        return !BitesTheDustService.isLodged(user)
                && super.summon(user, standPower, beforeTheSummon, addToWorld);
    }

    // Removing or replacing the Stand (stand remove, stand give ... true)
    // drops the block bomb; a recall does not, unlike 1.16 (owner's rule of 2026-11-05).
    @Override
    public StandTypePersistentData newDataInstance() {
        return new KillerQueenStandData(this);
    }

    private static final class KillerQueenStandData
            extends StandTypePersistentData {
        private KillerQueenStandData(KillerQueenStandType powerType) {
            super(powerType);
        }

        @Override
        public void onPowerCleared(
                Power<?> userPower, PowerType newType) {
            super.onPowerCleared(userPower, newType);
            KillerQueenStateService.onStandCleared(userPower.getUser());
        }
    }
}
