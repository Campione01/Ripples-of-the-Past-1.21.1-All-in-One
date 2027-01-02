package rotp.addons.twoh;

import rotp.addons.twoh.overwrite.CorpseCustody;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.theworld.TimeStopBlinkAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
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
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class TwohUtilityAbilities {
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, TheWorldOverHeavenAddon.MOD_ID);
    public static final DeferredHolder<AbilityType<?>, AbilityType<AscensionAbility>> ASCENSION =
            ABILITIES.register("ascension", key -> new AbilityType<>(key, AscensionAbility::new));
    public static final DeferredHolder<AbilityType<?>, AbilityType<GrabAbility>> GRAB =
            ABILITIES.register("grab", key -> new AbilityType<>(key, GrabAbility::new));
    public static final DeferredHolder<AbilityType<?>, AbilityType<BlinkAbility>> BLINK =
            ABILITIES.register("time_stop_blink", key -> new AbilityType<>(key, BlinkAbility::new));

    static final DeferredHolder<AbilityType<?>, AbilityType<TwohBarrageAbility>> BARRAGE =
            ABILITIES.register("barrage", key -> new AbilityType<>(key, TwohBarrageAbility::new));

    private TwohUtilityAbilities() {}

    static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
    }

    public static final class AscensionAbility extends StandEntityAbility {
        AscensionAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, AscensionAction::new);
            standAutoSummonMode(AutoSummonMode.DISABLED);
            setDefaultPhaseLength(ActionPhase.PERFORM, TwohAscension.DURATION_TICKS);
            // The user plays the main part, in a pose that has no steps.
            standUserWalkSpeed(0.0F);
        }

        @Override
        public boolean addToControlSchemeEditing() {
            return false;
        }

        @Override
        public boolean isUntoldWhileUnavailable() {
            return true;
        }

        @Override
        public boolean isAbilityAvailable(Power<?> power) {
            return super.isAbilityAvailable(power) && CorpsePower.mayAbsorb(power.getUser());
        }

        @Override
        public ConditionCheck checkConditions(Power<?> power) {
            if (!isAbilityAvailable(power) || !super.checkConditions(power).isPositive()) {
                return ConditionCheck.NEGATIVE;
            }
            if (power.getUser() instanceof ServerPlayer player) {
                StandEntity stand = StandPower.get(player).getSummonedStandEntity();
                var writes = TwohOverwriteRuntime.USERS.get(player);
                if (!power.canUsePower(this) || !player.isAlive() || player.isPassenger() || player.isSleeping()
                        || player.isFallFlying() || player.isSwimming() || TimeStopState.shouldFreezeOnServer(player)
                        || TimeStopRestrictions.isHeldByAbsoluteStop(stand) || stand.getCurStandAction() != null
                        || LivingComponentAction.getCurEntityAction(player, PowerClass.STAND) != null
                        || writes != null && writes.charge != null && writes.charge.self() != null) {
                    return ConditionCheck.NEGATIVE;
                }
            }
            return ConditionCheck.POSITIVE;
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            if (!(user instanceof ServerPlayer player) || method != InputMethod.CLICK) return null;
            StandPower power = StandPower.get(player);
            if (power == null || !checkConditions(power).isPositive()) return null;
            StandEntity stand = power.getSummonedStandEntity();
            EntityActionInstance action = initActionOnAbilityUse(level, player, stand, null);
            action.setStartedByClick(true);
            if (!CorpseCustody.absorbAllSilently(player)) return null;

            CorpsePower.markRitePlayed(player);
            TwohPayloads.sendAscension(player, stand.getId(), true);
            stand.fullSummonFromArms();
            LivingComponentAction.getComponent(stand).setAction(action, player, SyncType.TRACKING_AND_SELF);
            TwohVoice.ascensionFlash(player);
            CorpsePower.syncAvailability(player, false);
            buffering.setActionSuccess();
            return null;
        }
    }

    private static final class AscensionAction extends EntityActionInstance {
        AscensionAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            followYaw();
        }

        @Override
        public void actionTick() {
            followYaw();
        }

        // The normal head turn takes the Stand's yaw from the start of the tick, before it follows its user.
        private void followYaw() {
            LivingEntity user = getPowerUser();
            if (user != null && getPerformer() instanceof StandEntity stand && !stand.isManuallyControlled()) {
                stand.setYRot(user.getYRot());
                stand.yRotO = user.yRotO;
                stand.yBodyRot = user.yBodyRot;
                stand.yBodyRotO = user.yBodyRotO;
                stand.yHeadRot = user.yHeadRot;
                stand.yHeadRotO = user.yHeadRotO;
            }
        }
    }

    public static final class GrabAbility extends TwohGrabBlinkAbility {
        GrabAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }
    }

    public static final class BlinkAbility extends TimeStopBlinkAbility {
        BlinkAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            var before = user.position();
            HeldInput result = super.onKeyPress(level, user, input, method, clickHoldResolveTime, buffering);
            if (!level.isClientSide() && !before.equals(user.position())) {
                TwohVoice.trigger(user, TwohVoice.Trigger.BLINK);
            }
            return result;
        }
    }
}
