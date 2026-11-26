package rotp.core.impl.stands.goldexperience;

import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureTraits;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.api.creature.OrderTiming;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.orders.HomingOrder;
import rotp.core.impl.stands.goldexperience.orders.LifeformModifiers;
import rotp.core.impl.stands.goldexperience.orders.RideOrder;
import rotp.core.impl.stands.goldexperience.orders.ReturnOrder;
import rotp.core.impl.stands.goldexperience.orders.ScoutOrder;
import rotp.core.impl.stands.goldexperience.orders.StandAssaultOrder;
import rotp.core.impl.stands.goldexperience.orders.PresidentRoomOrder;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.StandSpecials.Special;
import rotp.core.powersystem.standpower.effect.UserStandEffects;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Gold Experience's side of creature orders: its commander profile {@code jojo_ripples:gold_experience} and its own
 * orders. The creator of a lifeform orders it while it still counts (past that it is free of him: the owner's
 * permanence) and while his Stand reverts lifeforms (Gold Experience, or an add-on's Stand that reuses its moveset);
 * the numbers are the Stand's own on the Stands page (StandSpecials; Gold Experience's values for any other Stand).
 */
public final class GoldExperienceOrders {
    public static final ResourceLocation PROFILE = JojoMod.resLoc("gold_experience");
    public static final int BIRTH_SLOTS = 1;
    private static final ResourceLocation GOLD_EXPERIENCE = JojoMod.resLoc("gold_experience");
    /** An automatic Attack on whoever its user hurt last (1.16's forgetful aggro). */
    public static final int IMPLICIT_ATTACK_TICKS = 200;

    public static final DeferredRegister<CreatureOrderType> ORDERS = DeferredRegister.create(
            JojoRegistries.CREATURE_ORDERS_REG_KEY, JojoMod.MOD_ID);

    /** 歸巢: goes for the origin of its source (the snake from Baby Face's remnant). */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> HOMING = ORDERS.register("homing",
            () -> CreatureOrderType.builder(OrderGroup.TARGET, new HomingOrder()).param(OrderParamKind.ENTITY)
                    .timing(OrderTiming.AT_BIRTH).build());
    /** 延時誕生: the object turns later (a trap). */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> DELAYED_BIRTH = ORDERS.register("delayed_birth",
            () -> CreatureOrderType.builder(OrderGroup.BIRTH, new LifeformModifiers.DelayedBirth()).param(OrderParamKind.TICKS)
                    .timing(OrderTiming.AT_BIRTH).build());
    /** 定時還原: turns back into its source when its time is up (the banana and Polpo's gun). */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> TIMED_RETURN = ORDERS.register("timed_return",
            () -> CreatureOrderType.builder(OrderGroup.MODIFIER, new LifeformModifiers.TimedReturn()).param(OrderParamKind.TICKS)
                    .timing(OrderTiming.AT_BIRTH).build());
    /** 毒性: its hits poison (the poisonous snake). */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> VENOM = ORDERS.register("venom",
            () -> CreatureOrderType.builder(OrderGroup.MODIFIER, new LifeformModifiers.Venom()).timing(OrderTiming.AT_BIRTH)
                    .requiresAny(CreatureTraits.CAN_ATTACK).build());
    /** 偵察: a flier keeps over a point and shows the foes near it. */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> SCOUT = ORDERS.register("scout",
            () -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new ScoutOrder()).param(OrderParamKind.POSITION)
                    .requires(CreatureTraits.FLIES).build());
    /** 騎乘: its owner can ride and steer it. */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> RIDE = ORDERS.register("ride",
            () -> CreatureOrderType.builder(OrderGroup.MODIFIER, new RideOrder()).requires(CreatureTraits.RIDEABLE).build());
    /** 成長: a young one becomes adult. */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> GROW = ORDERS.register("grow",
            () -> CreatureOrderType.builder(OrderGroup.INSTANT, new LifeformModifiers.Grow())
                    .requires(CreatureTraits.AGEABLE_BABY).build());
    /** 狂暴: Strength and Speed for a while. */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> FRENZY = ORDERS.register("frenzy",
            () -> CreatureOrderType.builder(OrderGroup.MODIFIER, new LifeformModifiers.Frenzy())
                    .requiresAny(CreatureTraits.CAN_ATTACK).build());
    /** 替身出擊: an Attack with its Stand out. */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> STAND_ASSAULT = ORDERS.register("stand_assault",
            () -> CreatureOrderType.builder(OrderGroup.TARGET, new StandAssaultOrder()).param(OrderParamKind.ENTITY)
                    .requires(CreatureTraits.HAS_STAND).build());

    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> PRESIDENT_ROOM = ORDERS.register("president_room",
            () -> CreatureOrderType.builder(OrderGroup.TARGET, new PresidentRoomOrder()).param(OrderParamKind.ENTITY)
                    .requires(CreatureTraits.MR_PRESIDENT).build());

    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> TOUCH_RETURN_TARGET = touchReturn(
            "touch_return_target", ReturnOrder.Trigger.ATTACK_TARGET, OrderParamKind.TICKS, OrderTiming.BOTH);
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> TOUCH_RETURN_ENTITY = touchReturn(
            "touch_return_entity", ReturnOrder.Trigger.CHOSEN_ENTITY, OrderParamKind.ENTITY, OrderTiming.ANY_TIME);
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> TOUCH_RETURN_TRAP = touchReturn(
            "touch_return_trap", ReturnOrder.Trigger.TRAP, OrderParamKind.TICKS, OrderTiming.BOTH);

    private GoldExperienceOrders() {}

    private static DeferredHolder<CreatureOrderType, CreatureOrderType> touchReturn(String id, ReturnOrder.Trigger trigger,
            OrderParamKind param, OrderTiming timing) {
        return ORDERS.register(id, () -> CreatureOrderType.builder(OrderGroup.MODIFIER, new ReturnOrder(trigger))
                .param(param).timing(timing).variantOf(TIMED_RETURN.getId()).build());
    }

    public static CommanderProfile profile() {
        CommanderProfile.Builder builder = CommanderProfile.builder(PROFILE)
                .issuer(GoldExperienceOrders::isCreatorOf)
                .appliesTo(player -> {
                    StandPower power = StandPower.get(player);
                    return power != null && power.hasPower() && GOLD_EXPERIENCE.equals(power.getPowerType().getId());
                })
                .maxCreaturesPerOrder(player -> StandSpecials.GE_ORDERS_PER_ISSUE.getInt(StandPower.get(player)))
                .birthOrderSlots(BIRTH_SLOTS)
                // every order of Gold Experience's has a time: no standing settings (the owner's Q5)
                .followerRules(FollowerRules.NONE)
                .stamina(CommanderProfile.StaminaPayer.STAND);
        builder.order(CoreOrders.FOLLOW.getId(), limits(StandSpecials.GE_ORDER_FOLLOW_SECONDS, 1, 0));
        builder.order(CoreOrders.STAY.getId(), limits(StandSpecials.GE_ORDER_STAY_SECONDS, 1, 0));
        builder.order(CoreOrders.GO_TO.getId(), limits(StandSpecials.GE_ORDER_GO_TO_SECONDS, 1, 0));
        builder.order(CoreOrders.ATTACK.getId(), limits(StandSpecials.GE_ORDER_ATTACK_SECONDS, 5, 10));
        builder.order(CoreOrders.GUARD.getId(), limits(StandSpecials.GE_ORDER_GUARD_SECONDS, 5, 5));
        builder.order(CoreOrders.STANCE.getId(), limits(StandSpecials.GE_ORDER_STANCE_SECONDS, 1, 0));
        builder.order(CoreOrders.RECALL.getId(), limits(null, 10, 0));
        builder.order(CoreOrders.CLEAR.getId(), limits(null, 0, 0));
        builder.order(CoreOrders.DISGUISE.getId(), limits(StandSpecials.GE_ORDER_DISGUISE_SECONDS, 5, 5));
        builder.order(HOMING.getId(), limits(StandSpecials.GE_ORDER_HOMING_SECONDS, 0, 0));
        builder.order(DELAYED_BIRTH.getId(), limits(StandSpecials.GE_ORDER_DELAYED_BIRTH_MAX_SECONDS, 0, 0));
        builder.order(TIMED_RETURN.getId(), limits(StandSpecials.GE_ORDER_TIMED_RETURN_MAX_SECONDS, 0, 0));
        builder.order(TOUCH_RETURN_TARGET.getId(), limits(StandSpecials.GE_ORDER_TIMED_RETURN_MAX_SECONDS, 0, 0));
        builder.order(TOUCH_RETURN_ENTITY.getId(), player ->
                OrderLimits.of(maxTicks(TOUCH_RETURN_ENTITY.getId(), StandPower.get(player)), 0, 0));
        builder.order(TOUCH_RETURN_TRAP.getId(), limits(StandSpecials.GE_ORDER_TIMED_RETURN_MAX_SECONDS, 0, 0));
        builder.order(VENOM.getId(), limits(StandSpecials.GE_ORDER_VENOM_SECONDS, 0, 0));
        builder.order(SCOUT.getId(), limits(StandSpecials.GE_ORDER_SCOUT_SECONDS, 20, 5));
        builder.order(RIDE.getId(), limits(StandSpecials.GE_ORDER_RIDE_SECONDS, 10, 5));
        builder.order(GROW.getId(), limits(null, 30, 5));
        builder.order(FRENZY.getId(), limits(StandSpecials.GE_ORDER_FRENZY_SECONDS, 60, 15));
        builder.order(STAND_ASSAULT.getId(), limits(StandSpecials.GE_ORDER_STAND_ASSAULT_SECONDS, 5, 10));
        builder.order(PRESIDENT_ROOM.getId(), OrderLimits.of(GECreatedLifeformEffect.COUNTED_TICKS, 0, 0));
        return builder.build();
    }

    /** The player made this creature with his Stand, it still counts, and his Stand reverts lifeforms. */
    public static boolean isCreatorOf(ServerPlayer player, Mob creature) {
        if (GoldExperienceLifeformRoster.revertAbility(StandPower.get(player)) == null) {
            return false;
        }
        long now = creature.level().getGameTime();
        return UserStandEffects.getEffectsTargetedBy(creature, ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                .anyMatch(record -> !record.isStopped() && record.getStandUser() == player && record.countsTowardLimit(now));
    }

    /**
     * The longest time of an order of this profile for the user's Stand, in ticks: Gold Experience's, by the user's
     * lifeform tier (Requiem's are longer). What its automatic and birth orders may last.
     */
    public static int maxTicks(ResourceLocation orderId, @Nullable StandPower power) {
        Special seconds = secondsOf(orderId);
        int ticks = seconds != null ? seconds.ticks(power) : 0;
        return ticks > 0 ? Math.max(1, Math.round(ticks * LifeformTier.of(power).orderTimeFactor())) : 0;
    }

    @Nullable
    private static Special secondsOf(ResourceLocation orderId) {
        if (orderId.equals(CoreOrders.FOLLOW.getId())) {
            return StandSpecials.GE_ORDER_FOLLOW_SECONDS;
        }
        if (orderId.equals(CoreOrders.ATTACK.getId())) {
            return StandSpecials.GE_ORDER_ATTACK_SECONDS;
        }
        if (orderId.equals(CoreOrders.GUARD.getId())) {
            return StandSpecials.GE_ORDER_GUARD_SECONDS;
        }
        if (orderId.equals(CoreOrders.STANCE.getId())) {
            return StandSpecials.GE_ORDER_STANCE_SECONDS;
        }
        if (orderId.equals(HOMING.getId())) {
            return StandSpecials.GE_ORDER_HOMING_SECONDS;
        }
        if (orderId.equals(DELAYED_BIRTH.getId())) {
            return StandSpecials.GE_ORDER_DELAYED_BIRTH_MAX_SECONDS;
        }
        if (orderId.equals(TIMED_RETURN.getId()) || orderId.equals(TOUCH_RETURN_TARGET.getId())
                || orderId.equals(TOUCH_RETURN_ENTITY.getId()) || orderId.equals(TOUCH_RETURN_TRAP.getId())) {
            return StandSpecials.GE_ORDER_TIMED_RETURN_MAX_SECONDS;
        }
        if (orderId.equals(VENOM.getId())) {
            return StandSpecials.GE_ORDER_VENOM_SECONDS;
        }
        return null;
    }

    private static Function<ServerPlayer, OrderLimits> limits(@Nullable Special seconds, double cooldownSeconds,
            float stamina) {
        return player -> {
            StandPower power = StandPower.get(player);
            return OrderLimits.seconds(seconds != null ? seconds.get(power) : 0.0D,
                    cooldownSeconds * StandSpecials.GE_ORDER_COOLDOWN_SCALE.get(power),
                    (float) (stamina * StandSpecials.GE_ORDER_STAMINA_SCALE.get(power)));
        };
    }
}
