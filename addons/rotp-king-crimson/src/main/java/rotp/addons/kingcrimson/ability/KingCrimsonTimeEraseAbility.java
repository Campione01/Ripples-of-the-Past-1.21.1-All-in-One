package rotp.addons.kingcrimson.ability;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonPhase5Spec;
import rotp.addons.kingcrimson.network.TemporalStateSyncPayload;
import rotp.addons.kingcrimson.state.KingCrimsonCreatureErase;
import rotp.addons.kingcrimson.state.KingCrimsonEraseStamina;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.api.temporal.TemporalSuspensionInput;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.hud_power.WindupIndicator;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.impl.stands._entitybase.StandEntityUnsummonAction;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.NoPoseStandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility.AutoSummonMode;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.util.sound.MultiSoundEventResolver;

public final class KingCrimsonTimeEraseAbility extends NoPoseStandEntityAbility implements TemporalSuspensionInput {
    public static final String NAME = "kingcrimson_timeerase";
    /** The owner, 2026-11-26: Time Erase charges for 15 ticks; a release from its 8th starts it (its wind-up). */
    public static final int CHARGE_TICKS = 15;
    public static final int MIN_RELEASE_TICKS = 8;

    public KingCrimsonTimeEraseAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, TimeEraseAction::new);
        partsRequired(StandPart.ARMS);
        standAutoSummonMode(AutoSummonMode.ARMS);
        setDefaultPhaseLength(ActionPhase.BUTTON_CHARGE, CHARGE_TICKS);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        cooldown(KingCrimsonPhase5Spec.TIME_ERASE_FIXED_COOLDOWN_TICKS);
        // The owner, 2026-11-26: as Star Platinum's time stop, a strong push or a stun breaks the charge.
        setWindupBreak(TimeStopAbility.STRONG_PUSH_WINDUP_BREAK);
    }

    @Override
    public int windupTicks(EntityActionInstance action) {
        return MIN_RELEASE_TICKS;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
        super.initActionFromConfig(action, level, user, performer);
        action.phasesLength.put(ActionPhase.BUTTON_CHARGE, user instanceof Player ? CHARGE_TICKS : 0);
        action.phasesLength.put(ActionPhase.PERFORM, 1);
        action.phasesLength.put(ActionPhase.RECOVERY, 0);
    }

    @Override
    public boolean chargeFiresAsItsLengthEnds(EntityActionInstance action) {
        return true;
    }

    @Override
    public WindupIndicator cl_windupIndicator(LivingEntity user, WindupIndicator indicator, float partialTick) {
        WindupIndicator charge = super.cl_windupIndicator(user, indicator, partialTick);
        if (charge != null && charge.maxValue > 1) {
            charge.minValue = MIN_RELEASE_TICKS;
            // a full charge earns Temporary Cancel when the server's suspensions are on: the core flashes it gold
            charge.fullUnlocksTemporaryCancel = user instanceof Player && TemporalStateSyncPayload.suspensionsOnAsTold();
        }
        return charge;
    }

    @Override
    public void appendWarnings(List<Component> tooltip, @Nullable Power<?> context, Player user) {
        // the player's own Variation key, as the core's skill texts name it
        tooltip.add(Component.translatable(getTranslationKey(".desc"), VariationKeyName.get()));
    }

    @Override
    public Ability replaceWithSubAbility(Power<?> context, AvailableAbilities abilities) {
        Ability end = context.getAbility(KingCrimsonEndTimeEraseAbility.NAME);
        return end != null && end.isAbilityAvailable(context) ? end : this;
    }

    @Nullable
    @Override
    public Snapshot temporalSuspensionSnapshot(ServerPlayer player) {
        return KingCrimsonTemporalStateService.suspensionSnapshot(player);
    }

    @Override
    public boolean performTemporalSuspensionInput(ServerPlayer player, Action action) {
        return KingCrimsonTemporalStateService.performSuspensionAction(player, action);
    }

    @Override
    public SlotIcons temporalSuspensionIcons() {
        return SlotIcons.TIME_ERASE;
    }

    @Override
    public int getCooldown(Power<?> context, int ticksHeld) {
        int byLength = KingCrimsonConfig.timeEraseCooldownTicks(ticksHeld);
        if (context instanceof StandPower power && power.getUser() != null && !power.isUserCreative()
                && power.getUser().hasEffect(ModStatusEffects.RESOLVE)
                && !PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(power)) {
            return byLength / 3;
        }
        return KingCrimsonConfig.configuredCooldown(super.getCooldown(context, ticksHeld), byLength);
    }

    @Override
    public ConditionCheck checkConditions(Power<?> context) {
        ConditionCheck check = super.checkConditions(context);
        if (check == ConditionCheck.NEGATIVE && context instanceof StandPower power && power.getUser() instanceof Player
                && !PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(power)
                && power.isAbilityOnCooldown(name())) {
            return negative("timeerase_cooldown");
        }
        return check;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) {
            return check;
        }
        if (!(context.getUser() instanceof Player player)) {
            if (context.getUser() instanceof Mob creature && KingCrimsonCreatureErase.bears(creature)) {
                return KingCrimsonCreatureErase.canBegin(creature)
                        ? ConditionCheck.POSITIVE
                        : negative("temporal_state_active");
            }
            return negative("player_only");
        }
        if (player instanceof ServerPlayer serverPlayer
                && !KingCrimsonTemporalStateService.canStartTimeErase(serverPlayer)) {
            return negative("temporal_state_active");
        }
        if (player.hasData(KingCrimsonAddon.TEMPORAL_STATE) && !KingCrimsonAddon.temporalState(player).isIdle()) {
            return negative("temporal_state_active");
        }
        return ConditionCheck.POSITIVE;
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
            InputMethod inputMethod, float clickHoldResolveTime, BufferingState bufferingState) {
        if (!(user instanceof ServerPlayer player)) {
            return super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, bufferingState);
        }
        var temporal = KingCrimsonAddon.temporalState(player);
        boolean fresh = !bufferingState.isBuffered();
        StandEntity retracting = fresh && temporal.isSecondErasePress(level.getGameTime()) ? retractingArms(player) : null;
        if (retracting != null) {
            retracting.stopRetraction();
        }
        if (fresh && isHeldPressHeldBack(player)) {
            EntityActionInstance held = AbilityInput.getHeldAction(player, PowerClass.STAND);
            if (held != null && !(held instanceof TimeEraseAction) && temporal.noteErasePress(true, true, level.getGameTime())) {
                AbilityInput.interruptHeldInputs(player, PowerClass.STAND);
                StandEntity stand = StandPower.get(player).getSummonedStandEntity();
                clearHeldAction(stand != null ? LivingComponentAction.getExistingComponent(stand) : null, held);
                clearHeldAction(LivingComponentAction.getExistingComponent(player, PowerClass.STAND), held);
            }
        }
        HeldInput input = super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, bufferingState);
        if (input instanceof TimeEraseAction action && bufferingState.isActionSuccess
                && temporal.noteErasePress(fresh, false, level.getGameTime())) {
            action.finishCharge(TimeStopLearning.MIN_RELEASE_TIME_STOP_TICKS, true);
            return null;
        }
        return input;
    }

    /*
     * UF4-CK-D04: the arms a first press called out go back as its charge ends, and their retraction takes no press
     * (StandUnsummonInstance.canBeCancelledInto), so a second press within the window waited it out and started no
     * emergency erase. That press stops it, as a full summon from the arms does.
     */
    @Nullable
    private static StandEntity retractingArms(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        return stand != null && stand.isArmsOnlyMode()
                && LivingComponentAction.getCurEntityAction(stand) instanceof StandEntityUnsummonAction.StandUnsummonInstance
                ? stand : null;
    }

    private static void clearHeldAction(@Nullable LivingComponentAction slot, EntityActionInstance held) {
        if (slot != null && slot.getAction() == held) {
            slot.setAction(null, SyncType.TRACKING_AND_SELF);
        }
    }

    private static ConditionCheck negative(String key) {
        return ConditionCheck.createNegative(Component.translatable("rotp_kingcrimson.message." + key));
    }

    public static final class TimeEraseAction extends EntityActionInstance {
        private boolean performStarted;

        public TimeEraseAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previousAction) {
            super.onActionSet(previousAction);
            if (getPerformer() instanceof StandEntity stand && !stand.level().isClientSide()) {
                stand.summonLockTicks = 0;
            }
        }

        @Override
        public void actionPerformStart() {
            if (performStarted || level().isClientSide()) {
                return;
            }
            performStarted = true;
            if (getPowerUser() instanceof Mob creature) {
                KingCrimsonCreatureErase.begin(creature);
                forceStop();
                syncPhaseChanges();
            } else if (getPowerUser() instanceof ServerPlayer player) {
                startErase(player, (KingCrimsonTimeEraseAbility) ability, CHARGE_TICKS, false);
            }
        }

        private void startErase(ServerPlayer player, KingCrimsonTimeEraseAbility eraseAbility,
                int chargeTicks, boolean emergency) {
            StandPower power = StandPower.get(player);
            int max = KingCrimsonConfig.timeEraseMaxTicks(power.getResolveLevel());
            if (max <= 0) {
                return;
            }
            int length = TimeStopLearning.getReleasedTimeStopTicks(max, chargeTicks, CHARGE_TICKS);
            int shortest = TimeStopLearning.getReleasedTimeStopTicks(max,
                    TimeStopLearning.MIN_RELEASE_TIME_STOP_TICKS, CHARGE_TICKS);
            if (!KingCrimsonTemporalStateService.beginChargedTimeErase(player, length,
                    !emergency && chargeTicks >= CHARGE_TICKS)) {
                return;
            }
            // The old start still empties a short bar, so the next upkeep ends an unpaid erase.
            float charged = KingCrimsonEraseStamina.payStart(
                    eraseAbility, power, KingCrimsonPhase5Spec.TIME_ERASE_ACTIVATION_STAMINA * length / max);
            KingCrimsonTemporalStateService.noteStartCharged(player, charged, charged * shortest / length);
            StandAbilityFatigue.chargeRepeat(power, eraseAbility, emergency);
            if (!eraseAbility.skipsShoutWhileSneaking(player)) {
                PacketDistributor.sendToPlayer(player, new PlayVoiceLinePacket(
                        MultiSoundEventResolver.resolve(KingCrimsonAddon.KINGCRIMSON_TIMEERASE),
                        SoundSource.VOICE, player.getId(), 1.0F, 1.0F, false));
            }
        }

        @Override
        public void onButtonStopHold() {
            if (getPhase() == ActionPhase.BUTTON_CHARGE) {
                finishCharge(curPhaseTick >= MIN_RELEASE_TICKS ? curPhaseTick : 0, false);
            }
        }

        private void finishCharge(int chargeTicks, boolean emergency) {
            KingCrimsonTimeEraseAbility erase = (KingCrimsonTimeEraseAbility) ability;
            if (chargeTicks > 0 && getPowerUser() instanceof ServerPlayer player && erase.canFireReleasedHold(this)) {
                startErase(player, erase, chargeTicks, emergency);
            }
            LivingComponentAction.getComponentForSlot(getPerformer(), actionSlot()).setAction(null, SyncType.TRACKING_AND_SELF);
        }
    }
}
