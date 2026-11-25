package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderEvent;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderView;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Creature orders (CreatureOrders): every order has a time limit counted in the creature's own ticks, which stopped time
 * does not spend and a save keeps; one order per group, a Go to putting the movement order aside and giving it back;
 * an Attack ends with its target; Clear ends them all; they end when the creature is no longer its issuer's or he may
 * no longer give them; and only the creature's owner, an order of his profile that fits the creature, a fitting
 * target, a spent cooldown and enough stamina let an order be given.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureOrderGameTests {
	static final String BATCH = "jojo_ripples_creature_orders";

	private CreatureOrderGameTests() {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void anOrderEndsAfterItsTicksOfTheCreature(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 125);
		CreatureScene.TestPlayer owner = scene.player("TimeOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		long[] ended = { -1L };
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == wolf && event.getReason() == OrderEndReason.EXPIRED) {
				ended[0] = wolf.level().getGameTime();
			}
		});
		long start = scene.level.getGameTime();
		scene.imposed(wolf, CoreOrders.STAY.get(), OrderParam.NONE, owner, 40);
		helper.runAfterDelay(39, () -> helper.assertTrue(CreatureOrders.has(wolf, CoreOrders.STAY.getId()),
				"CREATURE: a 40-tick Stay ended before its 40th tick"));
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(ended[0] - start == 40L,
					"CREATURE: a 40-tick Stay did not end at its 40th tick of the creature but " + (ended[0] - start)
							+ " (the wolf ticked " + wolf.tickCount + ", orders " + CreatureOrders.active(wolf) + ")");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void anOrderSurvivesASaveAndAReload(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 126);
		CreatureScene.TestPlayer owner = scene.player("SaveOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Vec3 point = scene.at(3, 3);
		OrderView given = scene.imposed(wolf, CoreOrders.STAY.get(),
				OrderParam.position(scene.level.dimension(), point), owner, 300);
		CompoundTag saved = new CompoundTag();
		wolf.saveWithoutId(saved);
		Wolf copy = EntityType.WOLF.create(scene.level);
		copy.load(saved);
		List<OrderView> reloaded = CreatureOrders.active(copy);
		helper.assertTrue(reloaded.size() == 1 && reloaded.get(0).id().equals(CoreOrders.STAY.getId())
				&& reloaded.get(0).ticksLeft() == given.ticksLeft() && reloaded.get(0).ticksTotal() == 300
				&& reloaded.get(0).param().equals(given.param()) && reloaded.get(0).issuer().equals(owner.getUUID()),
				"CREATURE: a Stay did not come back whole from a save: " + reloaded);
		copy.discard();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aNewMovementOrderReplacesTheOldAndAGoToGivesItBack(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 127);
		CreatureScene.TestPlayer owner = scene.player("GroupOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		List<OrderEndReason> ends = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == wolf) {
				ends.add(event.getReason());
			}
		});
		scene.imposed(wolf, CoreOrders.STAY.get(), OrderParam.NONE, owner, 600);
		scene.imposed(wolf, CoreOrders.FOLLOW.get(), OrderParam.NONE, owner, 600);
		helper.assertTrue(ids(wolf).equals(List.of(CoreOrders.FOLLOW.getId())) && ends.equals(List.of(OrderEndReason.REPLACED)),
				"CREATURE: a Follow did not replace the Stay: " + ids(wolf) + " " + ends);
		scene.imposed(wolf, CoreOrders.STAY.get(), OrderParam.NONE, owner, 600);
		Vec3 there = scene.at(4, 1);
		scene.imposed(wolf, CoreOrders.GO_TO.get(), OrderParam.position(scene.level.dimension(), there), owner, 600);
		helper.assertTrue(ids(wolf).equals(List.of(CoreOrders.GO_TO.getId())),
				"CREATURE: a Go to did not put the Stay aside: " + ids(wolf));
		wolf.moveTo(there.x, there.y, there.z, 0.0F, 0.0F);
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(ids(wolf).equals(List.of(CoreOrders.STAY.getId())),
					"CREATURE: the Stay did not come back when the Go to arrived: " + ids(wolf));
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void anAttackEndsWithItsTargetDeadOrBefriended(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 128);
		CreatureScene.TestPlayer owner = scene.player("AttackOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Pig pig = scene.mob(EntityType.PIG, scene.at(3, 1), false);
		Cat cat = scene.mob(EntityType.CAT, scene.at(3, 3), false);
		List<OrderEndReason> ends = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == wolf) {
				ends.add(event.getReason());
			}
		});
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(pig)).isOrdered(),
				"CREATURE premise: the Attack on the pig was refused");
		pig.kill();
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(ends.equals(List.of(OrderEndReason.TARGET_LOST)),
					"CREATURE: an Attack did not end with its dead target: " + ends);
			helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(cat)).isOrdered(),
					"CREATURE premise: the Attack on the stray cat was refused");
			cat.setTame(true, false);
			cat.setOwnerUUID(owner.getUUID());
			CreatureBonds.invalidate(cat);
		});
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(ends.equals(List.of(OrderEndReason.TARGET_LOST, OrderEndReason.TARGET_FRIENDLY)),
					"CREATURE: an Attack did not end when its target became the owner's: " + ends);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void clearEndsEveryOrder(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 129);
		CreatureScene.TestPlayer owner = scene.player("ClearOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Pig pig = scene.mob(EntityType.PIG, scene.at(3, 1), false);
		scene.imposed(wolf, CoreOrders.STAY.get(), OrderParam.NONE, owner, 600);
		scene.imposed(wolf, CoreOrders.ATTACK.get(), OrderParam.entity(pig), owner, 600);
		scene.imposed(wolf, CoreOrders.STANCE.get(), OrderParam.mode("defensive"), owner, 600);
		helper.assertTrue(CreatureOrders.active(wolf).size() == 3, "CREATURE premise: three orders");
		OrderResult cleared = CreatureOrders.issue(owner, wolf, CoreOrders.CLEAR.get(), OrderParam.NONE);
		helper.assertTrue(cleared.isOrdered() && CreatureOrders.active(wolf).isEmpty() && CreatureBonds.stanceOf(wolf)
				== rotp.core.api.creature.Stance.NATURAL, "CREATURE: Clear left orders: " + CreatureOrders.active(wolf));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void ordersEndWhenTheIssuerMayNoLongerGiveThemOrTheCreatureIsNotHis(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 130);
		CreatureScene.TestPlayer owner = scene.player("LostOwner", scene.at(0, 0));
		Wolf kept = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Wolf freed = scene.tamed(EntityType.WOLF, owner, scene.at(3, 1), false);
		List<OrderEndReason> keptEnds = new ArrayList<>();
		List<OrderEndReason> freedEnds = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == kept) {
				keptEnds.add(event.getReason());
			}
			else if (event.getCreature() == freed) {
				freedEnds.add(event.getReason());
			}
		});
		scene.imposed(kept, CoreOrders.STAY.get(), OrderParam.NONE, owner, 600);
		scene.imposed(freed, CoreOrders.STAY.get(), OrderParam.NONE, owner, 600);
		freed.setTame(false, false);
		freed.setOwnerUUID(null);
		CreatureBonds.invalidate(freed);
		owner.removeTag(CreatureScene.COMMANDER_TAG);
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(keptEnds.equals(List.of(OrderEndReason.ISSUER_LOST)),
					"CREATURE: an order outlived its issuer's right to give it: " + keptEnds);
			helper.assertTrue(freedEnds.equals(List.of(OrderEndReason.UNBONDED)),
					"CREATURE: an order outlived the creature's bond to its issuer: " + freedEnds);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void onlyTheOwnerGivesOnlyFittingOrders(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 131);
		CreatureScene.TestPlayer owner = scene.player("RuleOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("RuleStranger", scene.at(6, 0));
		StandPower power = scene.goldExperience(owner, false);
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(2, 1), false);
		Cow lifeform = scene.mob(EntityType.COW, scene.at(2, 3), false);
		scene.lifeform(power, lifeform);
		Cow stray = scene.mob(EntityType.COW, scene.at(4, 3), false);
		refused(helper, CreatureOrders.issue(stranger, wolf, CoreOrders.STAY.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_NOT_OWNER, "another player's order");
		refused(helper, CreatureOrders.issue(owner, stray, CoreOrders.STAY.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_NOT_OWNER, "an order to nobody's cow");
		refused(helper, CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(cat)),
				CreatureOrders.REFUSED_FRIENDLY_TARGET, "an Attack on the owner's cat");
		owner.pvp = false;
		refused(helper, CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(stranger)),
				CreatureOrders.REFUSED_CANNOT_HARM_PLAYER, "an Attack on a player the owner may not harm");
		owner.pvp = true;
		refused(helper, CreatureOrders.issue(owner, lifeform, CoreOrders.GUARD.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_NOT_FOR_KIND, "a Guard by a cow, which cannot fight");
		refused(helper, CreatureOrders.issue(owner, wolf, CoreOrders.STANCE.get(), OrderParam.mode("natural")),
				CreatureOrders.REFUSED_BAD_PARAM, "a Stance with no stance");
		refused(helper, CreatureOrders.issue(owner, wolf, CoreOrders.GO_TO.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_BAD_PARAM, "a Go to without a point");
		refused(helper, CreatureOrders.issue(owner, wolf, CoreOrders.GO_TO.get(),
				OrderParam.position(scene.level.dimension(), wolf.position().add(100.0D, 0.0D, 0.0D))),
				CreatureOrders.REFUSED_TOO_FAR, "a Go to 100 blocks away");
		refused(helper, CreatureOrders.issue(owner, Collections.nCopies(CreatureOrders.MAX_CREATURES_PER_ORDER + 1, wolf),
				CoreOrders.STAY.get(), OrderParam.NONE), CreatureOrders.REFUSED_TOO_MANY, "an order to 65 creatures");
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(stranger)).isOrdered(),
				"CREATURE: the owner's Attack on a player he may harm was refused");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void anOrderNeedsItsProfileItsCooldownAndItsStamina(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 132);
		CreatureScene.TestPlayer owner = scene.player("LimitOwner", scene.at(0, 0));
		Wolf limited = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		limited.removeTag(CreatureScene.TEST_TAG);
		limited.addTag(CreatureScene.LIMITED_TAG);
		refused(helper, CreatureOrders.issue(owner, limited, CoreOrders.GUARD.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_NOT_IN_PROFILE, "an order the profile does not give");
		helper.assertTrue(CreatureOrders.issue(owner, limited, CoreOrders.FOLLOW.get(), OrderParam.NONE).isOrdered(),
				"CREATURE premise: the limited profile's Follow was refused");
		refused(helper, CreatureOrders.issue(owner, limited, CoreOrders.FOLLOW.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_COOLDOWN, "the same order again within its cooldown");
		refused(helper, CreatureOrders.issue(owner, limited, CoreOrders.STAY.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_STAMINA, "an order its issuer has no stamina for");
		helper.succeed();
	}

	/** Owner Q7 and decision 2: a nullification ends what another user's Stand keeps up in its range, never the caster's. */
	@GameTest(template = "empty", batch = BATCH)
	public static void aNullificationEndsTheOrdersAStandKeepsUpButNotTheCastersOwn(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 144);
		CreatureScene.TestPlayer owner = scene.player("NullOwner", scene.at(0, -3));
		CreatureScene.TestPlayer caster = scene.player("NullCaster", scene.at(0, 0));
		Wolf kept = limitedWolf(scene, owner, scene.at(1, 1));
		Wolf castersOwn = limitedWolf(scene, caster, scene.at(1, -1));
		Wolf far = limitedWolf(scene, owner, scene.at(10, 10));
		Wolf free = scene.tamed(EntityType.WOLF, owner, scene.at(-1, 1), false);
		List<OrderEndReason> keptEnds = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == kept) {
				keptEnds.add(event.getReason());
			}
		});
		for (Wolf wolf : List.of(kept, far)) {
			helper.assertTrue(CreatureOrders.impose(wolf, CoreOrders.STAY.get(), OrderParam.NONE, owner.getUUID(),
					CreatureScene.LIMITED_PROFILE, 600, false, false) != null, "CREATURE premise: a Stay did not begin");
		}
		helper.assertTrue(CreatureOrders.impose(castersOwn, CoreOrders.STAY.get(), OrderParam.NONE, caster.getUUID(),
				CreatureScene.LIMITED_PROFILE, 600, false, false) != null, "CREATURE premise: the caster's Stay did not begin");
		scene.imposed(free, CoreOrders.STAY.get(), OrderParam.NONE, owner, 600);
		StandNullificationEvent.post(caster, caster.position(), 4.0D, JojoMod.resLoc("creature_test_nullification"));
		helper.assertTrue(CreatureOrders.active(kept).isEmpty() && keptEnds.equals(List.of(OrderEndReason.NULLIFIED)),
				"CREATURE: a nullification left an order its issuer's Stand keeps up: " + CreatureOrders.active(kept) + " " + keptEnds);
		helper.assertTrue(ids(castersOwn).equals(List.of(CoreOrders.STAY.getId())),
				"CREATURE: a nullification ended its caster's own order: " + ids(castersOwn));
		helper.assertTrue(ids(far).equals(List.of(CoreOrders.STAY.getId())),
				"CREATURE: a nullification ended an order out of its range: " + ids(far));
		helper.assertTrue(ids(free).equals(List.of(CoreOrders.STAY.getId())),
				"CREATURE: a nullification ended an order no Stand keeps up: " + ids(free));
		helper.succeed();
	}

	/** The owner: 「恐龍指令一般無時間限制」: a profile's order of time 0 (OrderLimits.UNLIMITED) lasts until it ends otherwise. */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void anUnlimitedOrderLastsUntilItIsEndedOtherwise(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 145);
		CreatureScene.TestPlayer owner = scene.player("UnlimitedOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		wolf.removeTag(CreatureScene.TEST_TAG);
		wolf.addTag(CreatureScene.UNLIMITED_TAG);
		Pig pig = scene.mob(EntityType.PIG, scene.at(4, 1), false);
		List<OrderEndReason> ends = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == wolf) {
				ends.add(event.getReason());
			}
		});
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.STAY.get(), OrderParam.NONE).isOrdered()
				&& CreatureOrders.issue(owner, wolf, CoreOrders.ATTACK.get(), OrderParam.entity(pig)).isOrdered(),
				"CREATURE: a profile's unlimited Stay or Attack was refused");
		helper.assertTrue(CreatureOrders.active(wolf).size() == 2 && CreatureOrders.active(wolf).stream().allMatch(OrderView::isUnlimited),
				"CREATURE: the orders of time 0 did not begin unlimited: " + CreatureOrders.active(wolf));
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(CreatureOrders.active(wolf).size() == 2 && ends.isEmpty(),
					"CREATURE: unlimited orders ended on their own: " + CreatureOrders.active(wolf) + " " + ends);
			CompoundTag saved = new CompoundTag();
			wolf.saveWithoutId(saved);
			Wolf copy = EntityType.WOLF.create(scene.level);
			copy.load(saved);
			helper.assertTrue(CreatureOrders.active(copy).size() == 2 && CreatureOrders.active(copy).stream().allMatch(OrderView::isUnlimited),
					"CREATURE: unlimited orders did not come back from a save: " + CreatureOrders.active(copy));
			copy.discard();
			pig.kill();
		});
		helper.runAfterDelay(64, () -> {
			helper.assertTrue(ends.equals(List.of(OrderEndReason.TARGET_LOST)),
					"CREATURE: an unlimited Attack did not end with its target: " + ends);
			helper.assertTrue(CreatureOrders.cancel(owner, wolf, CoreOrders.STAY.getId())
					&& ends.equals(List.of(OrderEndReason.TARGET_LOST, OrderEndReason.CANCELLED)) && CreatureOrders.active(wolf).isEmpty(),
					"CREATURE: an unlimited Stay was not cancelled: " + ends);
			helper.succeed();
		});
	}

	private static Wolf limitedWolf(CreatureScene scene, CreatureScene.TestPlayer owner, Vec3 pos) {
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, pos, false);
		wolf.removeTag(CreatureScene.TEST_TAG);
		wolf.addTag(CreatureScene.LIMITED_TAG);
		return wolf;
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void stoppedTimeSpendsNoneOfAnOrdersTime(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 133);
		CreatureScene.TestPlayer owner = scene.player("FrozenOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		scene.imposed(wolf, CoreOrders.STAY.get(), OrderParam.NONE, owner, 100);
		TimeStopState state = scene.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		int stop = -77310;
		try {
			helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(stop, 200, 200,
					new ChunkPos(wolf.blockPosition()), 2, -1, "creature_orders_test")), "CREATURE premise: could not stop time");
			for (int tick = 0; tick < 5; tick++) {
				helper.assertTrue(state.interruptTickEarly(wolf), "CREATURE premise: the stopped wolf was allowed to tick");
				wolf.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
			}
			helper.assertTrue(left(wolf) == 100, "CREATURE: stopped time spent a Stay's time: " + left(wolf) + " left");
		}
		finally {
			state.removeInstance(stop);
		}
		NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(wolf));
		helper.assertTrue(left(wolf) == 99, "CREATURE premise: a tick of the wolf spends a tick of its order: " + left(wolf));
		helper.succeed();
	}

	private static int left(Mob mob) {
		List<OrderView> orders = CreatureOrders.active(mob);
		return orders.isEmpty() ? -1 : orders.get(0).ticksLeft();
	}

	private static List<ResourceLocation> ids(Mob mob) {
		return CreatureOrders.active(mob).stream().map(OrderView::id).toList();
	}

	private static void refused(GameTestHelper helper, OrderResult result, String reason, String what) {
		helper.assertTrue(!result.isOrdered() && (OrderResult.REFUSAL_PREFIX + reason).equals(result.refusalKey()),
				"CREATURE: " + what + " was not refused with " + reason + " but " + result);
	}
}
