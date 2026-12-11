package rotp.addons.tusk.stand;

import java.util.function.Consumer;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.network.TuskActSummonedPayload;
import rotp.addons.tusk.state.TuskStateSync;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.util.functions.JojoModUtil;

public final class TuskStandType extends EntityStandType {
    public TuskStandType(
            StandStats stats,
            MovesetBuilder moveset,
            EntityType<? extends TuskEntity> entityType,
            ResourceLocation id) {
        super(stats, moveset, entityType, id);
        standControlType(StandControlType.CLOSE_RANGE_DIRECT);
        manualControl(true);
        distanceStrengthDecay(true);
        standDimensions(0.7F, 1.95F);
        summonSound(() -> TuskAddon.TUSK_SUMMON);
        unsummonSound(() -> TuskAddon.TUSK_UNSUMMON);
        ost(() -> TuskAddon.TUSK_OST);
    }

    public boolean canLeap(LivingEntity user) {
        return canLeap() && TuskAddon.isAct4User(user);
    }

    public static Holder<SoundEvent> actVoice(int act) {
        return switch (act) {
            case TuskAddon.ACT_2 -> TuskAddon.JOHNNY_ACT_2_SUMMON;
            case TuskAddon.ACT_3 -> TuskAddon.JOHNNY_ACT_3_SUMMON;
            case TuskAddon.ACT_4 -> TuskAddon.JOHNNY_ACT_4_SUMMON;
            default -> TuskAddon.JOHNNY_ACT_1_SUMMON;
        };
    }

    @Override
    protected void playSummonShout(LivingEntity user) {
        if (user != null && !user.level().isClientSide() && !StandManualInput.isShiftHeld(user)) {
            JojoModUtil.sayVoiceLine(user, actVoice(TuskAddon.act(user)),
                    ModSoundEvents.VOICELINE_STAND_SUMMON, 1.0F, 1.0F, 200, false);
        }
    }

    @Override
    public boolean summon(
            LivingEntity user,
            StandPower power,
            Consumer<StandEntity> beforeSummon,
            boolean addToWorld) {
        boolean summoned = super.summon(user, power, beforeSummon, addToWorld);
        if (summoned && user instanceof ServerPlayer player) {
            TuskStateSync.send(player);
        }
        return summoned;
    }

    @Override
    public void unsummon(LivingEntity user, StandPower power) {
        if (!user.level().isClientSide() && power.getSummonedStandEntity() instanceof TuskEntity stand
                && (stand.isNailAssaultBusy() || stand.isReturningFromNail())) {
            power.interruptHeldInputs();
            stand.cancelNailAssault();
            stand.stopRetraction();
            stand.retract();
        } else {
            super.unsummon(user, power);
        }
    }

    @Override
    public void forceUnsummon(LivingEntity user, StandPower power) {
        // The core asks every spectator tick and broadcasts even when the link is already empty.
        if (power.getSummonedStandEntity() != null) {
            super.forceUnsummon(user, power);
        }
    }

    public boolean summonAfterActChange(LivingEntity user, StandPower power) {
        if (user.level().isClientSide()
                || power.isSummoned()
                || !super.summon(user, power, stand -> {}, false)
                || !(power.getSummonedStandEntity() instanceof TuskEntity stand)) {
            return false;
        }
        finalizeStandSummonFromAction(user, power, stand, true);
        if (user instanceof ServerPlayer player) {
            TuskStateSync.send(player);
            JojoModUtil.sayVoiceLine(user, actVoice(stand.getAct()), 1.0F, 1.0F, 0, true);
            PacketDistributor.sendToPlayer(player, new TuskActSummonedPayload(stand.getId(), stand.getAct()));
        }
        return true;
    }
}
