package rotp.addons.ger.ability;

import javax.annotation.Nullable;

import rotp.core.api.power.AbilityRefusals;
import rotp.core.client.ui.hud_power.WindupIndicator;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerPlayerState;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.addons.ger.state.GerZeroingRules;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * The variation of Return to Zero sets the mark it goes back to, for nothing. While one stands, letting go of the key sets
 * a new one in its place, and holding it for {@link #WIPE_HOLD_TICKS} wipes the mark: no press does both.
 */
public final class GerReturnToZeroMarkAbility extends StandEntityAbility {
    public static final int WIPE_HOLD_TICKS = 20;

    public GerReturnToZeroMarkAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, SetMarkAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        standAutoSummonMode(AutoSummonMode.FULL);
    }

    @Override
    public boolean cl_runsWithStandRecalled(LivingEntity user) {
        return user instanceof Player player && GerReturnToZeroAbility.isMarkSet(player);
    }

    /** The rim of the slot, which both moves share. */
    @Override
    public float cl_timeLeftShare(LivingEntity user, float partialTick) {
        return cl_runsWithStandRecalled(user) ? 1.0F : 0.0F;
    }

    /** While a mark stands the key can be held: the slot shows how far, as that of any held move. */
    @Nullable
    @Override
    public WindupIndicator cl_windupIndicator(LivingEntity clientPlayer, WindupIndicator indicator, float partialTick) {
        if (!(clientPlayer instanceof Player player) || !GerReturnToZeroAbility.isMarkSet(player)) {
            return null;
        }
        long since = GoldExperienceRequiemAddon.playerState(player).markHeldSince();
        indicator.maxValue = WIPE_HOLD_TICKS;
        indicator.value = since == GerPlayerState.NOT_HELD ? -1.0F
                : Math.min(player.level().getGameTime() - since + partialTick, WIPE_HOLD_TICKS);
        return indicator;
    }

    @Override
    public ConditionCheck checkConditions(Power<?> context) {
        LivingEntity user = context != null ? context.getUser() : null;
        if (user != null && (GerZeroingRules.blocked(user.level()) || isFrozen(user)
                || user instanceof Player player && GerReturnToZeroAbility.isShowRunning(player))) {
            return ConditionCheck.NEGATIVE;
        }
        return super.checkConditions(context);
    }

    // The core lets a frozen user act through a Stand the stop leaves moving, as Requiem is. A mark cannot be set in it: the
    // one of the moment before the stop came by itself.
    private static boolean isFrozen(LivingEntity user) {
        return user.level().isClientSide()
                ? TimeStopState.shouldFreezeClientEntity(user) : TimeStopState.shouldFreezeOnServer(user);
    }

    @Override
    public HeldInput onKeyPress(
            Level level,
            LivingEntity user,
            FriendlyByteBuf extraClientInput,
            InputMethod inputMethod,
            float clickHoldResolveTime,
            BufferingState bufferingState) {
        if (user.level() != level || GerZeroingRules.blocked(level)) {
            return null;
        }
        if (user instanceof Player player && GerReturnToZeroAbility.isMarkSet(player)) {
            if (user instanceof ServerPlayer serverPlayer) {
                return GerRtzRewindService.holdMark(serverPlayer, () -> maySetMark(serverPlayer));
            }
            GoldExperienceRequiemAddon.playerState(player).setMarkHeldSince(level.getGameTime());
            return ClientHold.INSTANCE;
        }
        return super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, bufferingState);
    }

    // The key can go up long after it went down: what refused the press would refuse the letting go.
    private boolean maySetMark(ServerPlayer user) {
        StandPower power = StandPower.get(user);
        return power != null && user.isAlive() && power.canUsePower(this)
                && !isFrozen(user)
                && AbilityRefusals.refusal(this, power) == null;
    }

    /** What the user's own client keeps of the hold: since when, for the sign in the slot. */
    private enum ClientHold implements HeldInput {
        INSTANCE;

        @Override
        public void onKeyRelease(LivingEntity user) {
            if (user instanceof Player player) {
                GoldExperienceRequiemAddon.playerState(player).setMarkHeldSince(GerPlayerState.NOT_HELD);
            }
        }

        @Override
        public void onKeyReleaseBlocked(LivingEntity user) {
            onKeyRelease(user);
        }
    }

    public static final class SetMarkAction extends EntityActionInstance {
        public SetMarkAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (level() instanceof ServerLevel serverLevel
                    && getPowerUser() instanceof ServerPlayer player && player.level() == serverLevel
                    && !GerRtzRewindService.isRunning(player)) {
                GerRtzRewindService.setMark(serverLevel, player);
            }
        }
    }
}
