package rotp.addons.twoh;

import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.theworld.TimeStopBlinkAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

import net.minecraft.network.FriendlyByteBuf;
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

    public static void playAscension(StandEntity stand) {
        LivingEntity user = stand.getUser();
        if (user == null || user.level().isClientSide() || !TheWorldOverHeavenAddon.isTwoh(user)) {
            return;
        }
        var power = rotp.core.powersystem.standpower.StandPower.get(user);
        if (power.getMoveset().getAbility("ascension") instanceof AscensionAbility ability) {
            EntityActionInstance action = ability.createActionObj();
            ability.initActionFromConfig(action, stand.level(), user, stand);
            LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.TRACKING_AND_SELF);
        }
    }

    public static final class AscensionAbility extends StandEntityAbility {
        AscensionAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, EntityActionInstance::new);
            standAutoSummonMode(AutoSummonMode.DISABLED);
            setDefaultPhaseLength(ActionPhase.PERFORM, 60);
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
