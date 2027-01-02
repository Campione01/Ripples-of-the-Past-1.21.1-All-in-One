package rotp.addons.twoh;

import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class TwohOverwriteInputs {
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, TheWorldOverHeavenAddon.MOD_ID);
    static final DeferredHolder<AbilityType<?>, AbilityType<TouchAbility>> TOUCH =
            ABILITIES.register("overwrite_touch", key -> new AbilityType<>(key, TouchAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<OverHeavenAbility>> ULTIMATE =
            ABILITIES.register("over_heaven", key -> new AbilityType<>(key, OverHeavenAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<PageAbility>> PAGE =
            ABILITIES.register("overwrite_page", key -> new AbilityType<>(key, PageAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<QuickAbility>> QUICK =
            ABILITIES.register("overwrite_quick", key -> new AbilityType<>(key, QuickAbility::new));

    /** No key of a client has this id: such a press takes the place of none that he holds. */
    private static final short WITHOUT_KEY = -1;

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

    /**
     * A press of the touch that comes without its key. It goes the way of the key: what holds that press back holds this one
     * back too and says the same, and his Stand comes when it is away, in the arms' mode its arms as with the key.
     */
    static void press(ServerPlayer player, TouchPress press) {
        if (EntityTimeRates.isPersonallyFrozen(player)) return;
        var touch = StandPower.get(player).getAbility(TOUCH.getId().getPath());
        if (!AbilityInput.withConditionCheck(touch, player)) return;
        var extra = new FriendlyByteBuf(Unpooled.buffer());
        try (var arms = inputOf(player).pressByArms(TwohOverwriteRuntime.state(player).byArms)) {
            press.write(extra);
            AbilityInput.keyPress(WITHOUT_KEY, touch, player, extra, InputMethod.CLICK, 0, BufferingState.clickCanBuffer(), null);
            AbilityInput.keyRelease(WITHOUT_KEY, player);
        } finally {
            extra.release();
        }
    }

    private static EntityActionInputState inputOf(ServerPlayer player) {
        return player.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
    }

    /** Whether his Stand could begin a touch now, also while he speaks a write, when the key would stop that instead. Says nothing. */
    static boolean canTouch(ServerPlayer player) {
        var power = StandPower.get(player);
        return power.getAbility(TOUCH.getId().getPath()) instanceof TouchAbility touch && touch.allows(power).isPositive();
    }

    public interface Handler {
        ActionTarget strikeTarget(ServerPlayer player, TouchPress press);

        void strike(ServerPlayer player, TouchPress press);

        default boolean writeWithoutContact(ServerPlayer player, TouchPress press) {
            return false;
        }

        /**
         * The book. This press marks whom the key's touch would mark now, and the book opens on that one. Calls his Stand when
         * it is away.
         *
         * @return whether it opened
         */
        boolean openPage(ServerPlayer player);

        boolean startOverHeaven(ServerPlayer player);

        /**
         * A press while he speaks a write stops it. One that was meant for it and comes after its end begins nothing.
         *
         * @param shown whether his screen showed the write as he pressed; null when his client does not say
         * @return whether the press was a stop
         */
        default boolean stopWrite(ServerPlayer player, @Nullable Boolean shown) {
            return false;
        }

        /**
         * The press as far as it is no strike: what it writes on the world or on himself, which needs no touch, or a slot that
         * holds nothing. Calls his Stand when it is away.
         *
         * @return whether the press was used up
         */
        default boolean pressSpoken(ServerPlayer player, TouchPress press) {
            return false;
        }

        /**
         * He wants the facts of what this press meets, by its number: from now on only this one is answered.
         *
         * @param number {@link TouchPress#number}, never {@link TouchPress#NO_FACTS}
         */
        default void awaitFacts(ServerPlayer player, int number) {}

        /** The strip of quick writes opens on his client. Calls his Stand when it is away, but not its arms alone. */
        default void quickWheel(ServerPlayer player) {}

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
        if (!hasArms(power)) {
            return null;
        }
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null || !stand.isAlive() || stand.level() != user.level()) {
            return null;
        }
        return !stand.isArmsOnlyMode() || (stand.showArm(InteractionHand.MAIN_HAND)
                && stand.showArm(InteractionHand.OFF_HAND)) ? stand : null;
    }

    private static boolean hasArms(StandPower power) {
        return power.getStandInstance().map(stand -> stand.hasPart(StandPart.ARMS)).orElse(false);
    }

    /** The arms of the arms' mode are not enough. */
    private static ConditionCheck requireSummonedStand(Power<?> power) {
        StandEntity stand = summonedWithArms(power.getUser());
        return stand != null && !stand.isArmsOfMode() ? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
    }

    /**
     * Whether his Stand can write for him: it is out with its arms, or it is away and comes with the press, as does the
     * other arm where a click of the arms' mode has brought one.
     */
    private static boolean canWrite(@Nullable LivingEntity user) {
        if (summonedWithArms(user) != null) {
            return true;
        }
        if (user == null || !TheWorldOverHeavenAddon.isTwoh(user)) {
            return false;
        }
        StandPower power = StandPower.get(user);
        StandEntity stand = power.getSummonedStandEntity();
        return hasArms(power) && (!power.isSummoned() || stand != null && stand.isArmsOfMode());
    }

    private static ConditionCheck requireStandToWrite(Power<?> power) {
        return canWrite(power.getUser()) ? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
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
            standArmsForm(AutoSummonMode.ARMS);
            setDefaultPhaseLength(ActionPhase.PERFORM, 10);
        }

        /** Whatever holds his Stand back, he may always stop what he speaks. */
        @Override
        public ConditionCheck checkConditions(Power<?> power) {
            return power != null && speaks(power.getUser()) ? ConditionCheck.POSITIVE : super.checkConditions(power);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> power) {
            return requireStandToWrite(power);
        }

        /** While it is away the touch calls his Stand, and the rest of it to arms the arms' mode has left out; else it stays as it is. */
        @Override
        protected AutoSummonMode getAutoSummonMode(StandPower power, LivingEntity user) {
            StandEntity stand = power.getSummonedStandEntity();
            return power.isSummoned() && !(stand != null && stand.isArmsOfMode()) ? AutoSummonMode.DISABLED : AutoSummonMode.FULL;
        }

        /** What holds his Stand back from a touch, whatever he speaks. */
        private ConditionCheck allows(Power<?> power) {
            return super.checkConditions(power);
        }

        private static boolean speaks(@Nullable LivingEntity user) {
            return user instanceof ServerPlayer player ? TwohOverwriteCharges.speaking(player)
                    : user != null && user.level().isClientSide() && TwohClientHooks.get().speaking(user);
        }

        @Override
        public void writeExtraInput(FriendlyByteBuf output, LivingEntity user, boolean isClientPlayer) {
            if (isClientPlayer) TwohClientHooks.get().touchPress(user).write(output);
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            if (method != InputMethod.CLICK) return null;
            if (level.isClientSide()) TwohClientHooks.get().overwriteKey(user);
            Handler current = handler;
            if (user instanceof ServerPlayer player && current != null) {
                TwohOverwriteRuntime.state(player).byArms = inputOf(player).isPressByArms();
                if (buffering.isBuffered()) {
                    // an older strike: it does not stop what he began to speak since, and what holds it back still does
                    if (!allows(StandPower.get(player)).isPositive()) {
                        buffering.setToBuffer();
                        return null;
                    }
                } else if (usedUp(player, current, TouchPress.read(input), buffering)) {
                    return null;
                }
            }
            return super.onKeyPress(level, user, input, method, clickHoldResolveTime, buffering);
        }

        /** Whether nothing is left of the press for the Stand to strike with. */
        private boolean usedUp(ServerPlayer player, Handler current, TouchPress press, BufferingState buffering) {
            if (press.folds()) return true;
            if (press.slot() == null) {
                if (current.stopWrite(player, press.showsWrite())) return true;
            } else {
                // what he speaks lets every press through, to be stopped by it; this one is not meant to stop it
                var allowed = allows(StandPower.get(player));
                if (!allowed.isPositive()) {
                    ConditionCheck.sendActionFailedMessage(this, allowed, player);
                    return true;
                }
            }
            if (press.number() != TouchPress.NO_FACTS) current.awaitFacts(player, press.number());
            if (!current.pressSpoken(player, press)) return false;
            buffering.setActionSuccess();
            return true;
        }

        @Override
        public EntityActionInstance initActionOnAbilityUse(Level level, LivingEntity user, LivingEntity performer,
                @Nullable FriendlyByteBuf input) {
            Handler current = handler;
            if (!(user instanceof ServerPlayer player) || current == null || summonedWithArms(player) != performer) {
                return null;
            }
            TouchAction action = (TouchAction) super.initActionOnAbilityUse(level, user, performer, input);
            action.press = TouchPress.read(input);
            action.standRotationTarget = current.strikeTarget(player, action.press);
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

    /** The touch, and on a client every other move that the Stand makes under it ({@link TwohSelfStrike}). */
    static class TouchAction extends EntityActionInstance {
        private TouchPress press = TouchPress.PLAIN;
        private boolean wroteWithoutContact;

        TouchAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            Handler current = handler;
            if (current != null && getPowerUser() instanceof ServerPlayer player && !isRestoringInputLifecycle()) {
                wroteWithoutContact = current.writeWithoutContact(player, press);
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
                current.strike(player, press);
            }
        }

        /** It strikes its own user upright, whatever his height. */
        @Override
        public @Nullable Vec3 getStandLookTargetPosition(StandEntity stand, ActionTarget target) {
            LivingEntity user = getPowerUser();
            return user != null && target.getMainEntity() == user ? new Vec3(user.getX(), stand.getEyeY(), user.getZ()) : null;
        }
    }

    static final class OverHeavenAbility extends OverwriteStandAbility {
        static final ActionAnimIdentifier CAST_ANIM = ActionAnimIdentifier.getOrCreate("over_heaven_cast", false);
        static final int RELEASE_TICKS = 14;

        OverHeavenAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, OverHeavenAction::new);
            setButtonHoldPhase(ActionPhase.PERFORM);
            setDefaultPhaseLength(ActionPhase.RECOVERY, RELEASE_TICKS);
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
            if (current == null || chargingStand == null || !current.startOverHeaven(player)) {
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
            return requireStandToWrite(power);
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
            if (method == InputMethod.CLICK && user instanceof ServerPlayer player && current != null) {
                // the book is his whole Stand's, in the arms' mode too
                TwohOverwriteRuntime.state(player).byArms = false;
                if (current.openPage(player)) buffering.setActionSuccess();
            }
            return null;
        }
    }

    static final class QuickAbility extends OverwriteMenuAbility {
        QuickAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        /**
         * Variation + hold: the strip of quick writes is the client's alone (server brief 6.1). The core presses this ability
         * on the client too once it has resolved the hold, and that press opens the strip; the server calls his Stand for it.
         */
        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            if (method != InputMethod.HOLD || !canWrite(user)) {
                return null;
            }
            if (level.isClientSide()) {
                TwohClientHooks.get().quickWheel(user);
            }
            else if (user instanceof ServerPlayer player) {
                Handler current = handler;
                TwohOverwriteRuntime.state(player).byArms = inputOf(player).isPressByArms();
                if (current != null) current.quickWheel(player);
                buffering.setActionSuccess();
            }
            return null;
        }
    }
}
