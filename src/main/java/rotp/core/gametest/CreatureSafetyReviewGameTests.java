package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderEvent;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Relation;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.CreatureEvents;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.creature.OrderEngine;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureSafetyReviewGameTests {
	private static final String RECALL = "jojo_ripples_creature_review_recall";
	private static final String PERMANENCE = "jojo_ripples_ge_permanence";
	private static final int AGE = GECreatedLifeformEffect.COUNTED_TICKS + 20;
	private static final int TIMEOUT = AGE + GameTestWorldAge.SPARE_TICKS;

	private CreatureSafetyReviewGameTests() {}

	@GameTest(template = "empty", batch = RECALL)
	public static void recallWalksWithAPassengerWhileRidingOrWhileLeashed(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		CreatureScene.TestPlayer owner = scene.player("RecallOwner", scene.at(0, 0));
		Wolf carrying = recallWolf(scene, owner, 12, -3);
		Wolf riding = recallWolf(scene, owner, 12, 0);
		Wolf leashed = recallWolf(scene, owner, 12, 3);
		var passenger = scene.mob(EntityType.PIG, scene.at(12, -3), false);
		var vehicle = scene.entity(EntityType.MINECART, scene.at(12, 0));
		var holder = scene.player("RecallHolder", scene.at(12, 5));
		helper.assertTrue(passenger.startRiding(carrying, true), "Recall's passenger must be mounted");
		helper.assertTrue(riding.startRiding(vehicle, true), "Recall's riding wolf must be mounted");
		leashed.setLeashedTo(holder, true);
		helper.assertTrue(leashed.isLeashed(), "The third fixture must be leashed");
		Vec3 passengerBefore = passenger.position();
		Vec3 vehicleBefore = vehicle.position();
		Vec3 holderBefore = holder.position();
		for (Wolf wolf : List.of(carrying, riding, leashed)) {
			assertWalkingRecall(scene, owner, wolf);
		}
		helper.assertTrue(passenger.getVehicle() == carrying && passenger.position().equals(passengerBefore)
				&& riding.getVehicle() == vehicle && vehicle.position().equals(vehicleBefore)
				&& leashed.isLeashed() && holder.position().equals(holderBefore), "Recall disturbed the mount or leash");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = RECALL)
	public static void recallFindsTheNearestSupportedUnobstructedHazardFreeLanding(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		Vec3 from = scene.at(0.2, 0).add(0, 4, 0);
		CreatureScene.TestPlayer owner = scene.player("SafeRecall", from);
		Wolf wolf = recallWolf(scene, owner, 12, 0);
		BlockPos deck = BlockPos.containing(scene.at(0, 0).add(0, 3, 0));
		scene.block(deck, Blocks.MAGMA_BLOCK.defaultBlockState());
		scene.block(deck.east(), Blocks.STONE.defaultBlockState());
		scene.block(deck.east().above(), Blocks.STONE.defaultBlockState());
		scene.block(deck.west(), Blocks.STONE.defaultBlockState());
		scene.block(deck.east(3), Blocks.STONE.defaultBlockState());
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.RECALL.get(), OrderParam.NONE).isOrdered(),
				"Recall was refused");
		Vec3 safe = Vec3.atBottomCenterOf(deck.west().above());
		helper.assertTrue(wolf.position().equals(safe), "Recall did not land on the nearest safe floor: " + wolf.position());
		helper.succeed();
	}

	@GameTest(template = "empty", batch = RECALL)
	public static void recallWalksWhenThereIsNoSolidFloorInReach(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 198);
		CreatureScene.TestPlayer owner = scene.player("AirRecall", scene.at(0, 0).add(0, 9, 0));
		Wolf wolf = recallWolf(scene, owner, 12, 0);
		assertWalkingRecall(scene, owner, wolf);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_border")
	public static void recallKeepsTheWholeMobInsideTheWorldBorder(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 199);
		CreatureScene.TestPlayer owner = scene.player("BorderRecall", scene.at(0, 0));
		Wolf wolf = recallWolf(scene, owner, 12, 0);
		WorldBorder border = scene.level.getWorldBorder();
		double x = border.getCenterX();
		double z = border.getCenterZ();
		double size = border.getSize();
		try {
			border.setCenter(owner.getX() - 1.0D, owner.getZ());
			border.setSize(2.4D);
			helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.RECALL.get(), OrderParam.NONE).isOrdered(),
					"Border Recall was refused");
			helper.assertTrue(wolf.position().equals(scene.at(-1, 0)) && wolf.getBoundingBox().maxX < border.getMaxX(),
					"Recall put the mob across the world border");
		}
		finally {
			border.setCenter(x, z);
			border.setSize(size);
		}
		helper.succeed();
	}

	private static Wolf recallWolf(CreatureScene scene, CreatureScene.TestPlayer owner, int x, int z) {
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(x, z), false);
		wolf.removeTag(CreatureScene.TEST_TAG);
		wolf.addTag(CreatureScene.UNLIMITED_TAG);
		return wolf;
	}

	private static void assertWalkingRecall(CreatureScene scene, CreatureScene.TestPlayer owner, Wolf wolf) {
		Vec3 before = wolf.position();
		scene.helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.RECALL.get(), OrderParam.NONE).isOrdered(),
				"Walking Recall was refused");
		scene.helper.assertTrue(wolf.position().equals(before) && CreatureOrders.active(wolf).stream().anyMatch(
				order -> order.id().equals(CoreOrders.GO_TO.getId()) && owner.position().equals(order.param().position())),
				"Recall teleported the mob or lost its walking fallback");
	}

	@GameTest(template = "empty", batch = PERMANENCE, timeoutTicks = TIMEOUT)
	public static void aPermanentDeliveryBirdKeepsItsLifeformAndRecordAtTheAddressee(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 196);
			var owner = scene.player("DeliveryOwner", scene.at(0, 0));
			var addressee = scene.player("DeliveryTarget", scene.at(3, 0));
			var bird = scene.mob(EntityType.PARROT, scene.at(3, 1), false);
			var power = scene.goldExperience(owner, false);
			var record = agedRecord(scene, power, bird, 0);
			record.setFollowTarget(addressee.getUUID(), GETransformationEntity.FollowTargetMode.DELIVERY);
			power.userStandEffects.tick();
			helper.assertTrue(bird.isAlive() && !record.isStopped(), "A permanent delivery bird turned back at its addressee");
			GETransformationEntity.restoreEntitySource(bird, owner, new ItemStack(Items.STICK), null, null, null);
			helper.assertTrue(bird.isAlive(), "The shared restoration route accepted a permanent lifeform");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = PERMANENCE, timeoutTicks = TIMEOUT)
	public static void timedReturnEndsUnbondedWhenItsLifeformBecomesPermanent(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		var owner = scene.player("TimedOwner", scene.at(0, 0));
		var cow = EntityType.COW.create(scene.level);
		var pos = scene.at(3, 0);
		cow.moveTo(pos.x, pos.y, pos.z);
		scene.onClose(cow::discard);
		var power = scene.goldExperience(owner, false);
		List<OrderEndReason> reasons = returnReasons(scene, cow);
		long wait = Math.max(1L, AGE - scene.level.getGameTime());
		helper.runAfterDelay(wait, () -> {
			var record = agedRecord(scene, power, cow, 1);
			helper.assertTrue(record.countsTowardLimit(scene.level.getGameTime()), "The cow must still count when ordered");
			power.userStandEffects.tick();
			beginTimedReturn(helper, cow, owner.getUUID(), 1);
		});
		helper.runAfterDelay(wait + 1, () -> {
			OrderEngine.tick(cow);
			helper.assertTrue(cow.isAlive() && reasons.equals(List.of(OrderEndReason.UNBONDED)),
					"Timed Return did not end as UNBONDED at permanence: " + reasons);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = PERMANENCE, timeoutTicks = TIMEOUT)
	public static void aSavedTimedReturnCannotResumeOnAPermanentLifeform(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 198);
			var owner = scene.player("ReloadOwner", scene.at(0, 0));
			var cow = scene.mob(EntityType.COW, scene.at(3, 0), false);
			var template = scene.mob(EntityType.COW, scene.at(6, 0), false);
			var power = scene.goldExperience(owner, false);
			scene.lifeform(power, template);
			beginTimedReturn(helper, template, owner.getUUID(), 1);
			CompoundTag saved = CreatureOrderState.get(template).serializeNBT(scene.level.registryAccess());
			var record = agedRecord(scene, power, cow, 0);
			power.userStandEffects.tick();
			CreatureOrderState.get(cow).deserializeNBT(scene.level.registryAccess(), saved);
			List<OrderEndReason> reasons = returnReasons(scene, cow);
			OrderEngine.tick(cow);
			helper.assertTrue(cow.isAlive() && !record.isStopped() && reasons.equals(List.of(OrderEndReason.UNBONDED))
					&& CreatureOrders.active(cow).isEmpty(), "A saved Timed Return resumed beyond permanence: " + reasons);

			UUID issuer = owner.getUUID();
			CreatureOrders.cancel(owner, template, GoldExperienceOrders.TIMED_RETURN.getId());
			CreatureOrders.impose(template, CoreOrders.STAY.get(), OrderParam.NONE, issuer,
					GoldExperienceOrders.PROFILE, 30, false, false);
			CreatureOrders.impose(template, CoreOrders.GO_TO.get(), OrderParam.position(scene.level.dimension(), scene.at(8, 0)),
					issuer, GoldExperienceOrders.PROFILE, 30, false, false);
			CreatureOrderState.get(cow).deserializeNBT(scene.level.registryAccess(),
					CreatureOrderState.get(template).serializeNBT(scene.level.registryAccess()));
			List<OrderEndReason> parked = new ArrayList<>();
			scene.listen(CreatureOrderEvent.Stopped.class, event -> {
				if (event.getCreature() == cow && event.getOrder().id().equals(CoreOrders.STAY.getId())) {
					parked.add(event.getReason());
				}
			});
			helper.assertTrue(CreatureOrders.cancel(owner, cow, CoreOrders.GO_TO.getId()), "The saved Go To must be cancellable");
			helper.assertTrue(parked.equals(List.of(OrderEndReason.UNBONDED)) && CreatureOrders.active(cow).isEmpty(),
					"Cancelling Go To resumed a parked order on a permanent lifeform: " + parked);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = PERMANENCE, timeoutTicks = TIMEOUT)
	public static void deathOfAPermanentLifeformCannotRestoreItsSource(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 199);
			var owner = scene.player("DeadFormOwner", scene.at(0, 0));
			var cow = scene.mob(EntityType.COW, scene.at(3, 0), false);
			var power = scene.goldExperience(owner, false);
			agedRecord(scene, power, cow, 0);
			cow.setHealth(0);
			power.userStandEffects.tick();
			helper.assertTrue(!cow.isRemoved() && scene.level.getEntitiesOfClass(GETransformationEntity.class,
					cow.getBoundingBox().inflate(1)).isEmpty(), "A dead permanent lifeform began restoring its source");
			helper.succeed();
		});
	}

	private static GECreatedLifeformEffect agedRecord(CreatureScene scene, StandPower power, Mob creature, int ticksLeft) {
		var record = scene.lifeformCreatedAt(power, creature,
				scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS + ticksLeft);
		record.setSourceItem(new ItemStack(Items.STICK));
		return record;
	}

	private static void beginTimedReturn(GameTestHelper helper, Mob creature, UUID owner, int ticks) {
		helper.assertTrue(CreatureOrders.impose(creature, GoldExperienceOrders.TIMED_RETURN.get(),
				OrderParam.ticks(ticks), owner, GoldExperienceOrders.PROFILE, ticks, true, false) != null,
				"The fixture's Timed Return did not start");
	}

	private static List<OrderEndReason> returnReasons(CreatureScene scene, Mob creature) {
		List<OrderEndReason> reasons = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == creature && event.getOrder().id().equals(GoldExperienceOrders.TIMED_RETURN.getId())) {
				reasons.add(event.getReason());
			}
		});
		return reasons;
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_offline")
	public static void anOfflineOwnersTeamStillStopsTheWolfsTargetAndDamage(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var owner = scene.player("OfflineTeam", scene.at(0, 0));
		var mate = scene.player("OfflineMate", scene.at(3, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 0), false);
		var team = scene.team("offline_team", false, owner, mate);
		CreatureEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(owner));
		owner.discard();
		helper.assertTrue(CreatureBonds.ownerEntity(scene.level, owner.getUUID()) == null, "The owner must be offline");
		var server = scene.level.getServer();
		boolean pvp = server.isPvpAllowed();
		try {
			server.setPvpAllowed(true);
			team.setAllowFriendlyFire(true);
			helper.assertTrue(!CreatureBonds.relation(wolf, mate).isFriendly(),
					"The offline PvP fallback ignored the friendly-fire setting");
			team.setAllowFriendlyFire(false);
			float health = mate.getHealth();
			wolf.setTarget(mate);
			helper.assertTrue(wolf.getTarget() == null && !mate.hurt(scene.mobAttack(wolf), 2) && mate.getHealth() == health,
					"An offline owner's team did not block the wolf's target and damage");
		}
		finally {
			server.setPvpAllowed(pvp);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_offline")
	public static void anOfflineOwnersWolfRespectsServerPvpOff(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		var owner = scene.player("OfflinePvp", scene.at(0, 0));
		var stranger = scene.player("OfflineOther", scene.at(3, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 0), false);
		owner.discard();
		var server = scene.level.getServer();
		boolean pvp = server.isPvpAllowed();
		try {
			server.setPvpAllowed(true);
			helper.assertTrue(CreatureBonds.relation(wolf, stranger) == Relation.NEUTRAL, "The stranger must start neutral");
			server.setPvpAllowed(false);
			helper.assertTrue(CreatureBonds.refusesTarget(wolf, stranger)
					&& !stranger.hurt(scene.mobAttack(wolf), 2), "An offline owner's wolf ignored the server PvP switch");
		}
		finally {
			server.setPvpAllowed(pvp);
		}
		helper.succeed();
	}
}
