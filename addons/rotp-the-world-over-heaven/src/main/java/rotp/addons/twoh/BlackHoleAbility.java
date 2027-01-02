package rotp.addons.twoh;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.blackhole.BlackHoleAim;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

public final class BlackHoleAbility extends StandEntityAbility {
    private static final String ID = "black_hole";
    private static final int BLACK_HOLE_CHARGE_TICKS = 40;
    private static final int AIM_INTERVAL = 5;
    private static final int COLLAPSE_PERFORM_TICKS = 1;
    private static final ConditionCheck DISABLED = ConditionCheck.createNegative("black_hole_disabled");
    private static final ConditionCheck DIMENSION_BLOCKED = ConditionCheck.createNegative("black_hole_blocked_here");
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, TheWorldOverHeavenAddon.MOD_ID);
    public static final DeferredHolder<AbilityType<?>, AbilityType<BlackHoleAbility>> BLACK_HOLE =
            ABILITIES.register(ID, key -> new AbilityType<>(key, BlackHoleAbility::new));

    private BlackHoleAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, BlackHoleAction::new);
        standAutoSummonMode(AutoSummonMode.DISABLED);
        partsRequired(StandPart.ARMS);
        setButtonHoldPhase(ActionPhase.BUTTON_CHARGE);
        setDefaultPhaseLength(ActionPhase.BUTTON_CHARGE, BLACK_HOLE_CHARGE_TICKS);
        setDefaultPhaseLength(ActionPhase.WINDUP, 4);
        setDefaultPhaseLength(ActionPhase.PERFORM, 2);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 6);
    }

    public static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, BlackHoleAbility::interrupt);
    }

    @Override
    public ConditionCheck checkMainModLogicConditions(Power<?> power) {
        return enabled() ? super.checkMainModLogicConditions(power) : DISABLED;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return availability(power.getUser());
    }

    @Override
    protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, Power<?> power) {
        return availability(power.getUser());
    }

    @Override
    public void stopHeldActionOnFailedCheck(EntityActionInstance action) {
        if (action instanceof BlackHoleAction cast && action.getPowerUser() instanceof ServerPlayer player) {
            cast.cancel(player);
        }
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
        return false;
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
            float clickHoldResolveTime, BufferingState buffering) {
        return method == InputMethod.HOLD && user instanceof ServerPlayer && availability(user).isPositive()
                ? super.onKeyPress(level, user, input, method, 0, buffering) : null;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        if (action.getPhase() == ActionPhase.BUTTON_CHARGE) {
            return ActionAnimIdentifier.getOrCreate("black_hole_charge", false);
        }
        // Phase lengths are part of the core's action state sent to tracking clients.
        return ActionAnimIdentifier.getOrCreate(action.phasesLength.getFloat(ActionPhase.PERFORM) == COLLAPSE_PERFORM_TICKS
                ? "black_hole_collapse" : "black_hole_release", false);
    }

    public static boolean charging(@Nullable LivingEntity user) {
        return chargeOf(user) != null;
    }

    @Nullable
    private static BlackHoleAction chargeOf(@Nullable LivingEntity user) {
        var power = user != null ? StandPower.get(user) : null;
        var stand = power != null ? power.getSummonedStandEntity() : null;
        return stand != null && stand.getCurStandAction() instanceof BlackHoleAction cast
                && cast.getPhase() == ActionPhase.BUTTON_CHARGE ? cast : null;
    }

    private static void interrupt(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() > 4
                && chargeOf(player) instanceof BlackHoleAction cast) {
            cast.cancel(player);
            StandPower.get(player).setAbilityCooldown(ID, 100);
            PowerAbilityScope.run(player, PowerClass.STAND, TheWorldOverHeavenAddon.id(ID), () ->
                    player.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 20), player));
            TwohVoice.overwriteInterrupted(player);
        }
    }

    private static boolean enabled() {
        return TwohConfig.enabled() && TwohConfig.value(TwohConfig.ALLOW_BLACK_HOLE);
    }

    private static ConditionCheck availability(@Nullable LivingEntity user) {
        if (!enabled()) {
            return DISABLED;
        }
        if (user != null && TwohConfig.overwriteBlocked(user.level())) {
            return DIMENSION_BLOCKED;
        }
        return ConditionCheck.noMessage(summonedWithArms(user) != null);
    }

    @Nullable
    private static StandEntity summonedWithArms(@Nullable LivingEntity user) {
        if (user == null || !user.isAlive() || user.isSpectator() || !TheWorldOverHeavenAddon.isTwoh(user)) {
            return null;
        }
        var power = StandPower.get(user);
        if (!power.getStandInstance().map(stand -> stand.hasPart(StandPart.ARMS)).orElse(false)) {
            return null;
        }
        var stand = power.getSummonedStandEntity();
        // the arms of the arms' mode are not enough
        if (stand == null || !stand.isAlive() || stand.level() != user.level() || stand.isArmsOfMode()) {
            return null;
        }
        return !stand.isArmsOnlyMode() || (stand.showArm(InteractionHand.MAIN_HAND)
                && stand.showArm(InteractionHand.OFF_HAND)) ? stand : null;
    }

    private static final class BlackHoleAction extends EntityActionInstance {
        private boolean chargeVisible;
        private int aimTicks;
        @Nullable private BlackHoleAim.Target releaseTarget;
        private float releaseYaw;

        BlackHoleAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected boolean shouldHoldPhaseAtEnd() {
            return getPhase() == ActionPhase.BUTTON_CHARGE;
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            if (!(getPowerUser() instanceof ServerPlayer player) || !(getPerformer() instanceof StandEntity stand)
                    || isRestoringInputLifecycle()) {
                return;
            }
            if (getPhase() != ActionPhase.BUTTON_CHARGE || summonedWithArms(player) != stand
                    || !availability(player).isPositive()) {
                forceStop();
                return;
            }
            if (BlackHoleRuntime.collapse(player)) {
                phasesLength.put(ActionPhase.BUTTON_CHARGE, 0.0F);
                phasesLength.put(ActionPhase.PERFORM, (float) COLLAPSE_PERFORM_TICKS);
                phasesLength.put(ActionPhase.RECOVERY, 5.0F);
                setPhaseStart(ActionPhase.WINDUP);
                return;
            }
            if (TwohOverwriteCharges.speaking(player)) {
                forceStop();
                return;
            }
            chargeVisible = true;
            TwohPayloads.broadcast(player, new BlackHoleFxPayload("CHARGE", player.getId(), stand.getId(), -1,
                    player.level().getGameTime(), BLACK_HOLE_CHARGE_TICKS, List.of(), "", null, false, 0, "", 0));
        }

        @Override
        public void actionTick() {
            if (getPowerUser() instanceof ServerPlayer player && getPhase() == ActionPhase.BUTTON_CHARGE
                    && chargeVisible && ++aimTicks == AIM_INTERVAL) {
                aimTicks = 0;
                var target = BlackHoleAim.compute(player.level(), player, getPerformer(), 1);
                var refusal = BlackHoleRuntime.preview(player, target);
                TwohPayloads.send(player, new BlackHoleFxPayload("AIM", player.getId(), getPerformer().getId(), -1,
                        0, 0, List.of(), "", target.centre(), target.clamped(), target.aimedDistance(),
                        refusal == null ? "" : refusal.code(), refusal == null ? 0 : refusal.number()));
            }
        }

        @Override
        public void onButtonStopHold() {
            if (!(getPowerUser() instanceof ServerPlayer player) || !(getPerformer() instanceof StandEntity stand)
                    || getPhase() != ActionPhase.BUTTON_CHARGE || !chargeVisible) {
                return;
            }
            if (getPhaseTick() < BLACK_HOLE_CHARGE_TICKS || !((BlackHoleAbility) ability).canFireReleasedHold(this)) {
                cancel(player);
                return;
            }
            var target = BlackHoleAim.compute(player.level(), player, stand, 1);
            var refusal = BlackHoleRuntime.preview(player, target);
            if (refusal != null) {
                refuse(player, refusal);
                cancel(player);
                return;
            }
            releaseTarget = target;
            releaseYaw = (stand.isManuallyControlled() ? stand : player).getViewYRot(1);
            setPhaseStart(ActionPhase.WINDUP);
            syncPhaseChanges();
            var centre = target.centre();
            player.serverLevel().playSound(null, centre.x, centre.y, centre.z,
                    TheWorldOverHeavenAddon.sound("black_hole_form").get(), SoundSource.PLAYERS, 1, 1);
        }

        @Override
        public void onSetPhase(ActionPhase phase) {
            if (phase != ActionPhase.PERFORM || releaseTarget == null
                    || !(getPowerUser() instanceof ServerPlayer player) || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            var target = releaseTarget;
            releaseTarget = null;
            if (summonedWithArms(player) != stand) {
                cancelVisual(player);
                return;
            }
            // The core enters PERFORM at the end of the fourth WINDUP tick.
            var refusal = BlackHoleRuntime.open(player, stand, target, releaseYaw);
            if (refusal != null) {
                refuse(player, refusal);
                cancelVisual(player);
            }
            else {
                TwohVoice.trigger(player, TwohVoice.Trigger.DARK_ENERGY);
            }
            chargeVisible = false;
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance replacement) {
            if (getPowerUser() instanceof ServerPlayer player) {
                cancelVisual(player);
            }
        }

        private void refuse(ServerPlayer player, BlackHoleRuntime.Refusal refusal) {
            switch (refusal.code()) {
                case "DISABLED" -> ConditionCheck.sendActionFailedMessage((BlackHoleAbility) ability, DISABLED, player);
                case "DIMENSION_BLOCKED" -> ConditionCheck.sendActionFailedMessage(
                        (BlackHoleAbility) ability, DIMENSION_BLOCKED, player);
                case "ALREADY_OPEN" -> {
                    return;
                }
                default -> {
                    if (refusal.code().equals("NO_SOULS")) {
                        StandPower.get(player).setAbilityCooldown(ID, 20);
                    }
                    TwohPayloads.send(player, new BlackHoleFxPayload("REFUSED", player.getId(), getPerformer().getId(), -1,
                            0, 0, List.of(), "", null, false, 0, refusal.code(), refusal.number()));
                }
            }
        }

        private void cancel(ServerPlayer player) {
            cancelVisual(player);
            forceStop();
            syncPhaseChanges();
        }

        private void cancelVisual(ServerPlayer player) {
            releaseTarget = null;
            if (chargeVisible) {
                chargeVisible = false;
                TwohPayloads.broadcast(player, new BlackHoleFxPayload("CANCEL", player.getId(), getPerformer().getId(), -1,
                        0, 0, List.of(), "", null, false, 0, "", 0));
            }
        }
    }
}
