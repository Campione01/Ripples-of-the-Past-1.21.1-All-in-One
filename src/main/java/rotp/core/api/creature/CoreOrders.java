package rotp.core.api.creature;

import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.subsystems.creature.orders.AttackOrder;
import rotp.core.subsystems.creature.orders.ClearOrder;
import rotp.core.subsystems.creature.orders.DisguiseOrder;
import rotp.core.subsystems.creature.orders.FollowOrder;
import rotp.core.subsystems.creature.orders.GoToOrder;
import rotp.core.subsystems.creature.orders.GuardOrder;
import rotp.core.subsystems.creature.orders.HuntOrder;
import rotp.core.subsystems.creature.orders.RecallOrder;
import rotp.core.subsystems.creature.orders.StanceOrder;
import rotp.core.subsystems.creature.orders.StayOrder;

import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The orders every profile may offer. A profile picks which of them it offers and with which numbers
 * ({@link CommanderProfile.Builder#order}); its creatures do the rest.
 */
public final class CoreOrders {
	public static final DeferredRegister<CreatureOrderType> ORDERS = DeferredRegister.create(
			JojoRegistries.CREATURE_ORDERS_REG_KEY, JojoMod.MOD_ID);

	/** 跟隨: keeps near its issuer, or near the entity given (an automatic order: the thrower, the addressee). */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> FOLLOW = ORDERS.register("follow",
			() -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new FollowOrder()).param(OrderParamKind.OPTIONAL_ENTITY)
					.timing(OrderTiming.BOTH).build());
	/** 待命: holds a point (where it stands without a parameter). */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> STAY = ORDERS.register("stay",
			() -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new StayOrder())
					.param(OrderParamKind.OPTIONAL_POSITION).build());
	/** 前往: goes to a point, then the movement order before it comes back. */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> GO_TO = ORDERS.register("go_to",
			() -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new GoToOrder()).param(OrderParamKind.POSITION)
					.pushesMovement().build());
	/** 攻擊: holds a target. */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> ATTACK = ORDERS.register("attack",
			() -> CreatureOrderType.builder(OrderGroup.TARGET, new AttackOrder()).param(OrderParamKind.ENTITY)
					.requiresAny(CreatureTraits.CAN_ATTACK | CreatureTraits.HAS_STAND).build());
	/**
	 * 追獵 (the owner: 自動尋路追蹤某個玩家去攻擊): goes after a player anywhere in its dimension and attacks him near; it
	 * walks only where entities tick and loads no chunk ({@link HuntOrder}).
	 */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> HUNT = ORDERS.register("hunt",
			() -> CreatureOrderType.builder(OrderGroup.TARGET, new HuntOrder()).param(OrderParamKind.ENTITY)
					.requiresAny(CreatureTraits.CAN_ATTACK | CreatureTraits.HAS_STAND).anyDistance().build());
	/** 護衛: keeps near its ward (its issuer without a parameter) and fights who threatens it. */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> GUARD = ORDERS.register("guard",
			() -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new GuardOrder()).param(OrderParamKind.OPTIONAL_ENTITY)
					.timing(OrderTiming.BOTH).requiresAny(CreatureTraits.CAN_ATTACK | CreatureTraits.HAS_STAND).build());
	/** 姿態: passive, defensive or aggressive (mode parameter). */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> STANCE = ORDERS.register("stance",
			() -> CreatureOrderType.builder(OrderGroup.STANCE, new StanceOrder()).param(OrderParamKind.MODE)
					.timing(OrderTiming.BOTH).build());
	/** 召回: a Go to its issuer. */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> RECALL = ORDERS.register("recall",
			() -> CreatureOrderType.builder(OrderGroup.INSTANT, new RecallOrder()).build());
	/** 全部取消: ends every order but the birth modifiers. */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> CLEAR = ORDERS.register("clear",
			() -> CreatureOrderType.builder(OrderGroup.INSTANT, new ClearOrder()).build());
	/** 偽裝埋伏: hides in a block or a non-living entity until a foe comes near ({@link CreatureDisguise}). */
	public static final DeferredHolder<CreatureOrderType, CreatureOrderType> DISGUISE = ORDERS.register("disguise",
			() -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new DisguiseOrder()).param(OrderParamKind.HIDING_PLACE)
					.requires(CreatureTraits.BELOW_MEDIUM).build());

	private CoreOrders() {}
}
