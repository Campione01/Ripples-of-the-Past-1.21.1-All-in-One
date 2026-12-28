package rotp.addons.ger.ability;

import rotp.core.api.power.AbilityRefusals;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerRtzKingCrimson;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.addons.ger.state.GerZeroingRules;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * One skill, two uses: the first notes the chunks round its user and stays lit, the second returns them to zero. Held with
 * the variation key while it is lit, it goes out without a trace.
 */
public final class GerReturnToZeroAbility
        extends StandEntityAbility {
    /** Chunks on each side of the user's chunk at the first use. */
    public static final int CHUNK_RADIUS = 6;
    /** How long it stays lit if nothing ends it before. */
    public static final int DURATION_TICKS = 6_000;
    public static final int COOLDOWN_TICKS = 160;
    /** Asked at the first use, taken at the second. */
    public static final float STAMINA_COST = 200.0F;

    public GerReturnToZeroAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, ReturnToZeroAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        cooldown(COOLDOWN_TICKS);
        standAutoSummonMode(AutoSummonMode.FULL);
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(
            InputMethod inputMethod) {
        return false;
    }

    /** Lit for this player, as this side knows it. */
    private static boolean isLit(Player player) {
        return player instanceof ServerPlayer serverPlayer
                ? GerRtzRewindService.isRunning(serverPlayer)
                : GoldExperienceRequiemAddon.playerState(player).returnToZeroEndsAt() > 0L;
    }

    @Override
    public boolean cl_runsWithStandRecalled(LivingEntity user) {
        return user instanceof Player player && isLit(player);
    }

    @Override
    public float cl_timeLeftShare(LivingEntity user, float partialTick) {
        if (!(user instanceof Player player) || !isLit(player)) {
            return 0;
        }
        long endsAt = GoldExperienceRequiemAddon.playerState(player).returnToZeroEndsAt();
        return (endsAt - player.level().getGameTime() - partialTick) / DURATION_TICKS;
    }

    @Override
    public ConditionCheck checkConditions(Power<?> context) {
        if (context != null && context.getUser() != null && GerZeroingRules.blocked(context.getUser().level())) {
            return ConditionCheck.NEGATIVE;
        }
        // These presses end an existing effect without scheduling a rewind action.
        if (context instanceof StandPower power && power.getUser() instanceof Player player
                && player.isAlive() && power.canUsePower(this) && canInterrupt(player)) {
            ConditionCheck refusal = AbilityRefusals.refusal(this, context);
            return refusal == null ? ConditionCheck.POSITIVE : refusal;
        }
        return super.checkConditions(context);
    }

    private static boolean canInterrupt(Player player) {
        boolean hasPresentation = player instanceof ServerPlayer serverPlayer
                ? GerRtzRewindService.hasActivePresentation(serverPlayer)
                : GoldExperienceRequiemAddon.playerState(player).returnToZeroPresentationActive();
        return hasPresentation || GerRtzKingCrimson.canBreakEpitaphPrediction(player);
    }

    @Override
    public ConditionCheck checkSpecificConditions(
            Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        if (!base.isPositive()
                || !(context instanceof StandPower power)) {
            return base;
        }
        if (!(power.getUser() instanceof Player player)) {
            return ConditionCheck.NEGATIVE;
        }
        // 1.16 ReturnToZero.checkSpecificConditions, which Resolve does not lift.
        return !isLit(player) && power.usesStamina() && power.getStamina() < STAMINA_COST
                ? ConditionCheck.createNegative("no_stamina")
                : ConditionCheck.POSITIVE;
    }

    /**
     * Owner Q9: its holder may press it while frozen in someone else's stopped
     * time. This ability gives him no sight in it (canUserSeeInStoppedTime
     * stays false); what he sees there is through the Requiem he controls, which
     * the stop leaves moving.
     */
    @Override
    public boolean canBeUsedInStoppedTime(Power<?> context) {
        return true;
    }

    // ---- the press

    @Override
    public void writeExtraInput(FriendlyByteBuf buf, LivingEntity user, boolean isClientPlayer) {
        if (isClientPlayer) {
            buf.writeBoolean(StandManualInput.isShiftHeld(user));
            buf.writeBoolean(user instanceof Player player && isLit(player));
        }
    }

    @Override
    public HeldInput onKeyPress(
            Level level,
            LivingEntity user,
            FriendlyByteBuf extraClientInput,
            InputMethod inputMethod,
            float clickHoldResolveTime,
            BufferingState bufferingState) {
        // The slot may have been checked before a dimension change in this tick.
        if (user.level() != level || GerZeroingRules.blocked(level)) {
            return null;
        }
        if (user instanceof ServerPlayer player && canInterrupt(player)) {
            StandPower power = StandPower.get(player);
            if (power == null || !player.isAlive() || !power.canUsePower(this)
                    || AbilityRefusals.refusal(this, power) != null) {
                return null;
            }
            // A press which breaks Epitaph does nothing else, even during a presentation.
            if (GerRtzKingCrimson.breaksEpitaphPrediction(player)
                    || GerRtzRewindService.forceClosePresentation(player)) {
                return null;
            }
            if (!super.checkConditions(power).isPositive()) {
                return null;
            }
        }
        boolean lit = user instanceof ServerPlayer player && isLit(player);
        if (user instanceof ServerPlayer player) {
            // who sends nothing has not said what they saw: a creature's press, a test's
            boolean told = extraClientInput != null && extraClientInput.isReadable(2);
            boolean variationKey = told && extraClientInput.readBoolean();
            // A press that comes late, or waited for the Stand, does what its user meant or nothing.
            if (told && extraClientInput.readBoolean() != lit
                    || lit && GerRtzRewindService.justBegun(player)) {
                return null;
            }
            // The variation report precedes the click. Neither it nor the click's own bit can authorize a rewind.
            if (variationKey || Boolean.TRUE.equals(StandManualInput.getServerVariationKey(player))) {
                if (!lit) return null;
                GerRtzRewindService.holdToCancel(player);
                return CancelHold.INSTANCE;
            }
        }
        HeldInput initiated = super.onKeyPress(
                level,
                user,
                extraClientInput,
                inputMethod,
                clickHoldResolveTime,
                bufferingState);
        if (initiated instanceof ReturnToZeroAction action) {
            action.zeroes = lit;
            if (action.getPerformer() != null
                    && cannotWaitForItsTick(user, action.getPerformer())) {
                performAtOnce(action);
                return null;
            }
        }
        return initiated;
    }

    // The tick of a frozen performer does not advance a Stand's summon, and
    // another's lockdown sends every action into recovery on its next tick.
    private static boolean cannotWaitForItsTick(
            LivingEntity user, LivingEntity performer) {
        return TimeStopState.shouldFreezeOnServer(user)
                || GoldExperienceRequiemAddon.livingState(user)
                        .returnToZeroDisabled()
                || GoldExperienceRequiemAddon.livingState(performer)
                        .returnToZeroDisabled();
    }

    private static void performAtOnce(ReturnToZeroAction action) {
        LivingComponentAction actionComponent =
                LivingComponentAction.getComponent(
                        action.getPerformer());
        try {
            action.setPhase(ActionPhase.PERFORM, 0);
            action.syncPhaseChanges();
            action.actionPerformStart();
        }
        finally {
            if (actionComponent.getAction() == action) {
                actionComponent.setAction(
                        null, SyncType.TRACKING_AND_SELF);
            }
        }
    }

    /** Only a completed hold ends the mark. A release or interruption just stops counting. */
    private enum CancelHold implements HeldInput {
        INSTANCE;

        @Override
        public void onKeyRelease(LivingEntity user) {
            if (user instanceof ServerPlayer player) {
                GerRtzRewindService.letGoOfCancel(player);
            }
        }

        @Override
        public void onKeyReleaseBlocked(LivingEntity user) {
            onKeyRelease(user);
        }
    }

    public static final class ReturnToZeroAction
            extends EntityActionInstance {
        /** Which of the two uses the press was: by the time of the action it does that one or nothing. */
        private boolean zeroes;

        public ReturnToZeroAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel serverLevel)) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (!(user instanceof ServerPlayer player) || player.level() != serverLevel
                    || GerZeroingRules.blocked(serverLevel)) {
                return;
            }
            // EPITAPH-ARCH 3.7: before anything else is looked at.
            if (GerRtzKingCrimson.breaksEpitaphPrediction(player)
                    || GerRtzRewindService.forceClosePresentation(player)) {
                return;
            }
            if (!zeroes) {
                GerRtzRewindService.begin(serverLevel, player);
            }
            else if (ability instanceof GerReturnToZeroAbility rtz) {
                GerRtzRewindService.zero(serverLevel, player, rtz);
            }
        }
    }
}
