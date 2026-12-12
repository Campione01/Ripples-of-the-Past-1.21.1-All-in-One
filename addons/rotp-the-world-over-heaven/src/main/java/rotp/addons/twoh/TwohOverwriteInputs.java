package rotp.addons.twoh;

import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.addons.twoh.net.TwohClientHooks;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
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
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class TwohOverwriteInputs {
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, TheWorldOverHeavenAddon.MOD_ID);
    static final DeferredHolder<AbilityType<?>, AbilityType<TouchAbility>> TOUCH =
            ABILITIES.register("overwrite_touch", key -> new AbilityType<>(key, TouchAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<WorldHoldAbility>> CHARGE =
            ABILITIES.register("reality_overwrite", key -> new AbilityType<>(key, WorldHoldAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<OverHeavenAbility>> ULTIMATE =
            ABILITIES.register("over_heaven", key -> new AbilityType<>(key, OverHeavenAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<PageAbility>> PAGE =
            ABILITIES.register("overwrite_page", key -> new AbilityType<>(key, PageAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<QuickAbility>> QUICK =
            ABILITIES.register("overwrite_quick", key -> new AbilityType<>(key, QuickAbility::new));

    @Nullable private static Handler handler;

    private TwohOverwriteInputs() {}

    static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
    }

    public static void setHandler(Handler inputHandler) {
        handler = Objects.requireNonNull(inputHandler);
    }

    @Nullable
    static Handler handler() {
        return handler;
    }

    public interface Handler {
        ActionTarget strikeTarget(ServerPlayer player);

        void strike(ServerPlayer player);

        default boolean writeWithoutContact(ServerPlayer player) {
            return false;
        }

        boolean openPage(ServerPlayer player);

        boolean startOverHeaven(ServerPlayer player);

        /** Owner decision 10: the selected world rule, time flow or area write is cast by holding X. */
        default boolean startWorldHold(ServerPlayer player) {
            return false;
        }

        boolean tickCharge(ServerPlayer player);

        /**
         * The release may fire if the runtime also validates the charge and its required duration.
         *
         * @return whether at least one overwrite of the charge took effect: the Stand then plays its release
         */
        boolean releaseCharge(ServerPlayer player, boolean fire);
    }

    @Nullable
    private static StandEntity summonedWithArms(@Nullable LivingEntity user) {
        if (user == null || !TheWorldOverHeavenAddon.isTwoh(user)) {
            return null;
        }
        StandPower power = StandPower.get(user);
        if (!power.getStandInstance().map(stand -> stand.hasPart(StandPart.ARMS)).orElse(false)) {
            return null;
        }
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null || !stand.isAlive() || stand.level() != user.level()) {
            return null;
        }
        return !stand.isArmsOnlyMode() || (stand.showArm(InteractionHand.MAIN_HAND)
                && stand.showArm(InteractionHand.OFF_HAND)) ? stand : null;
    }

    private static ConditionCheck requireSummonedStand(Power<?> power) {
        return summonedWithArms(power.getUser()) != null ? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
    }

    private abstract static class OverwriteStandAbility extends StandEntityAbility {
        OverwriteStandAbility(AbilityType<?> type, AbilityId id,
                Function<EntityActionType, ? extends EntityActionInstance> actionFactory) {
            super(type, id, actionFactory);
            standAutoSummonMode(AutoSummonMode.DISABLED);
            partsRequired(StandPart.ARMS);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> power) {
            return requireSummonedStand(power);
        }
    }

    static final class TouchAbility extends OverwriteStandAbility {
        TouchAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, TouchAction::new);
            setDefaultPhaseLength(ActionPhase.PERFORM, 10);
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            return method == InputMethod.CLICK
                    ? super.onKeyPress(level, user, input, method, clickHoldResolveTime, buffering) : null;
        }

        @Override
        public EntityActionInstance initActionOnAbilityUse(Level level, LivingEntity user, LivingEntity performer,
                @Nullable FriendlyByteBuf input) {
            Handler current = handler;
            if (!(user instanceof ServerPlayer player) || current == null || summonedWithArms(player) != performer) {
                return null;
            }
            TouchAction action = (TouchAction) super.initActionOnAbilityUse(level, user, performer, input);
            action.standRotationTarget = current.strikeTarget(player);
            return action;
        }

        @Override
        protected boolean keepsTaskTargetType(StandEntity stand, ActionTarget target) {
            return target.getType() != ActionTarget.TargetType.EMPTY;
        }

        @Override
        protected boolean keepsTaskTargetEntity(StandEntity stand, Entity target) {
            return target.isAlive();
        }
    }

    private static final class TouchAction extends EntityActionInstance {
        private boolean wroteWithoutContact;

        TouchAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            Handler current = handler;
            if (current != null && getPowerUser() instanceof ServerPlayer player && !isRestoringInputLifecycle()) {
                wroteWithoutContact = current.writeWithoutContact(player);
            }
            if (getPerformer() instanceof StandEntity stand && !stand.level().isClientSide()
                    && !standRotationTarget.isEmpty(stand.level())) {
                setStandFrontOffsetFromTarget(stand, standRotationTarget, 0, stand.getMaxRange());
            }
        }

        @Override
        public void actionPerformStart() {
            Handler current = handler;
            if (!wroteWithoutContact && current != null && getPowerUser() instanceof ServerPlayer player
                    && summonedWithArms(player) == getPerformer()) {
                current.strike(player);
            }
        }
    }

    /** The world hold: the cast clip's PERFORM loops while held, its RECOVERY is the release. */
    static final class WorldHoldAbility extends OverHeavenAbility {
        static final ActionAnimIdentifier WORLD_ANIM = ActionAnimIdentifier.getOrCreate("overwrite_cast", false);
        static final int WORLD_RELEASE_TICKS = 8;

        WorldHoldAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, WORLD_RELEASE_TICKS);
        }

        @Override
        public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
            return WORLD_ANIM;
        }

        @Override
        boolean start(Handler current, ServerPlayer player) {
            return current.startWorldHold(player);
        }
    }

    static class OverHeavenAbility extends OverwriteStandAbility {
        static final ActionAnimIdentifier CAST_ANIM = ActionAnimIdentifier.getOrCreate("over_heaven_cast", false);
        static final int RELEASE_TICKS = 14;

        OverHeavenAbility(AbilityType<?> type, AbilityId id) {
            this(type, id, RELEASE_TICKS);
        }

        OverHeavenAbility(AbilityType<?> type, AbilityId id, int releaseTicks) {
            super(type, id, OverHeavenAction::new);
            setButtonHoldPhase(ActionPhase.PERFORM);
            setDefaultPhaseLength(ActionPhase.RECOVERY, releaseTicks);
        }

        boolean start(Handler current, ServerPlayer player) {
            return current.startOverHeaven(player);
        }

        @Override
        public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
            return CAST_ANIM;
        }

        @Override
        public boolean performsInUsersStandPowerSlot() {
            return true;
        }

        @Override
        public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
            return false;
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            if (method != InputMethod.HOLD || !(user instanceof ServerPlayer) || summonedWithArms(user) == null
                    || handler == null) {
                return null;
            }
            HeldInput started = super.onKeyPress(level, user, input, method, clickHoldResolveTime, buffering);
            if (started instanceof OverHeavenAction charge && charge.activeHandler == null) {
                buffering.isActionSuccess = false;
                return null;
            }
            return started;
        }

        @Override
        protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, Power<?> power) {
            return requireSummonedStand(power);
        }

        @Override
        public void stopHeldActionOnFailedCheck(EntityActionInstance action) {
            if (action instanceof OverHeavenAction charge && action.getPowerUser() instanceof ServerPlayer player) {
                charge.finish(player, false);
            }
        }
    }

    private static final class OverHeavenAction extends EntityActionInstance {
        @Nullable private Handler activeHandler;
        @Nullable private StandEntity chargingStand;

        OverHeavenAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public boolean posesItsStand() {
            return true;
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            if (!(getPowerUser() instanceof ServerPlayer player) || isRestoringInputLifecycle()) {
                return;
            }
            Handler current = handler;
            chargingStand = summonedWithArms(player);
            if (current == null || chargingStand == null || !((OverHeavenAbility) ability).start(current, player)) {
                forceStop();
                return;
            }
            activeHandler = current;
        }

        @Override
        public void actionTick() {
            if (activeHandler != null && getPowerUser() instanceof ServerPlayer player
                    && (summonedWithArms(player) != chargingStand || !activeHandler.tickCharge(player))) {
                finish(player, false);
            }
        }

        @Override
        public void onButtonStopHold() {
            if (getPowerUser() instanceof ServerPlayer player) {
                finish(player, summonedWithArms(player) == chargingStand
                        && ((OverHeavenAbility) ability).canFireReleasedHold(this));
            }
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance replacement) {
            if (getPowerUser() instanceof ServerPlayer player) {
                endCharge(player, false);
            }
        }

        // the release is only a picture: any other move takes over from it at once
        @Override
        public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
            return super.canBeCancelledInto(cancellingAbility)
                    || getPhase() == ActionPhase.RECOVERY && !isOfAbility(cancellingAbility);
        }

        private void finish(ServerPlayer player, boolean fire) {
            if (endCharge(player, fire) && getPhase() == ActionPhase.PERFORM) {
                startRecovery();
                return;
            }
            forceStop();
            syncPhaseChanges();
        }

        private boolean endCharge(ServerPlayer player, boolean fire) {
            Handler current = activeHandler;
            activeHandler = null;
            return current != null && current.releaseCharge(player, fire);
        }
    }

    private abstract static class OverwriteMenuAbility extends Ability {
        OverwriteMenuAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
            partsRequired(StandPart.ARMS);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> power) {
            return requireSummonedStand(power);
        }
    }

    static final class PageAbility extends OverwriteMenuAbility {
        PageAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            Handler current = handler;
            if (method == InputMethod.CLICK && user instanceof ServerPlayer player && current != null
                    && summonedWithArms(player) != null && current.openPage(player)) {
                buffering.setActionSuccess();
            }
            return null;
        }
    }

    static final class QuickAbility extends OverwriteMenuAbility {
        QuickAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        /**
         * Variation + hold: the wheel is the client's alone (server brief 6.1). The core presses this ability on the
         * client too once it has resolved the hold, and that press opens the wheel; the server only takes the input.
         */
        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            if (method != InputMethod.HOLD || summonedWithArms(user) == null) {
                return null;
            }
            if (level.isClientSide()) {
                TwohClientHooks.get().quickWheel();
            }
            else if (user instanceof ServerPlayer) {
                buffering.setActionSuccess();
            }
            return null;
        }
    }
}
