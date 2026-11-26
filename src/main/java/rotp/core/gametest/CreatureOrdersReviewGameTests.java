package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;

import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderEvent;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.LifeformReflection;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.StandTuning;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.creature.OrderEngine;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureOrdersReviewGameTests {
	private static final String ORDERS = "jojo_ripples_creature_review_orders";
	private static final String AI = "jojo_ripples_creature_review_stand_ai";
	private static final String ASSAULT = "jojo_ripples_creature_review_assault";
	private static final int AGE = GECreatedLifeformEffect.COUNTED_TICKS + 20;
	private static final ResourceLocation SETTER = JojoMod.resLoc("creature_review_stand");

	private CreatureOrdersReviewGameTests() {}

	@GameTest(template = "empty", batch = ORDERS)
	public static void goToCannotResumeInAnotherDimension(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var owner = scene.player("PortalOrder", scene.at(0, 0));
		var wolf = scene.tamed(EntityType.WOLF, owner, scene.at(2, 0), false);
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.GO_TO.get(),
				OrderParam.position(scene.level.dimension(), scene.at(10, 0))).isOrdered(), "The fixture could not order Go To");
		var other = scene.level.getServer().getLevel(Level.NETHER);
		helper.assertTrue(other != null && other != scene.level, "The fixture needs its other dimension");
		var loaded = EntityType.WOLF.create(other);
		loaded.setOwnerUUID(owner.getUUID());
		loaded.moveTo(wolf.getX(), wolf.getY(), wolf.getZ());
		loaded.getTags().addAll(wolf.getTags());
		scene.onClose(loaded::discard);
		CreatureOrderState.get(loaded).deserializeNBT(other.registryAccess(),
				CreatureOrderState.get(wolf).serializeNBT(scene.level.registryAccess()));
		OrderEngine.tick(loaded);
		helper.assertTrue(CreatureOrders.active(loaded).isEmpty() && MobControl.current(loaded, ControlSlot.MOVE) == null,
				"The saved destination resumed at numeric coordinates in another dimension");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = ORDERS)
	public static void panelCancellationEndsMatchingParkedOrdersWithoutResumingThem(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		var owner = scene.player("CancelParked", scene.at(0, 0));
		var wolf = scene.tamed(EntityType.WOLF, owner, scene.at(3, 0), false);
		List<ResourceLocation> cancelled = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == wolf && event.getReason() == OrderEndReason.CANCELLED) {
				cancelled.add(event.getOrder().id());
			}
		});
		OrderParam point = OrderParam.position(scene.level.dimension(), scene.at(9, 0));
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.GUARD.get(), OrderParam.NONE).isOrdered()
				&& CreatureOrders.issue(owner, wolf, CoreOrders.GO_TO.get(), point).isOrdered(), "The fixture could not park Guard");
		ClFollowerPanelPacket.cancel(List.of(wolf.getUUID()), null).handle(owner);
		helper.assertTrue(CreatureOrders.active(wolf).isEmpty()
				&& cancelled.containsAll(List.of(CoreOrders.GUARD.getId(), CoreOrders.GO_TO.getId())),
				"Cancel All resumed the parked Guard");

		CreatureOrders.impose(wolf, CoreOrders.GUARD.get(), OrderParam.NONE, owner.getUUID(), CreatureScene.TEST_PROFILE, 50, false, false);
		CreatureOrders.impose(wolf, CoreOrders.GO_TO.get(), point, owner.getUUID(), CreatureScene.TEST_PROFILE, 50, false, false);
		helper.assertTrue(CreatureOrders.cancel(owner, wolf, CoreOrders.GUARD.getId())
				&& CreatureOrders.has(wolf, CoreOrders.GO_TO.getId()), "Cancelling the parked Guard affected the active Go To");
		CreatureOrders.cancel(owner, wolf, CoreOrders.GO_TO.getId());
		helper.assertTrue(CreatureOrders.active(wolf).isEmpty(), "A separately cancelled parked Guard came back");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_reflection_age", timeoutTicks = AGE + GameTestWorldAge.SPARE_TICKS)
	public static void permanentAttackersReflectAndCountingAttackersKeepTheLegacyExemption(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 196);
			var owner = scene.player("ReflectOwner", scene.at(0, 0));
			var other = scene.player("ReflectOther", scene.at(5, 0));
			var power = scene.goldExperience(owner, false);
			var otherPower = scene.goldExperience(other, false);
			var id = power.getPowerType().getId();
			var target = scene.mob(EntityType.COW, scene.at(1, 0), false);
			var older = scene.mob(EntityType.COW, scene.at(4, 0), false);
			var younger = scene.mob(EntityType.COW, scene.at(6, 0), false);
			scene.lifeform(power, target);
			scene.lifeformCreatedAt(otherPower, older, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS);
			scene.lifeform(otherPower, younger);
			var reflects = new ArrayList<net.minecraft.world.entity.LivingEntity>();
			LifeformReflection.registerReflector(id, (creator, victim, attacker, source, amount) -> reflects.add(attacker));
			scene.onClose(() -> LifeformReflection.forget(id));
			float before = target.getHealth();
			target.hurt(scene.mobAttack(older), 2.0F);
			helper.assertTrue(target.getHealth() == before && reflects.equals(List.of(older)),
					"A permanent tracked attacker bypassed the reflector");
			target.invulnerableTime = 0;
			target.hurt(scene.mobAttack(younger), 2.0F);
			helper.assertTrue(target.getHealth() < before && reflects.equals(List.of(older)),
					"Reflection changed the legacy rule for a counting attacker");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_reflection_origin")
	public static void aBondedAttackersStandCannotDispatchFriendlyReflection(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var owner = scene.player("OriginOwner", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var target = scene.mob(EntityType.COW, scene.at(2, 0), false);
		scene.lifeform(power, target);
		var wolf = scene.tamed(EntityType.WOLF, owner, scene.at(4, 0), false);
		var wolfPower = scene.mobStand(wolf, JojoMod.resLoc("crazy_diamond"));
		helper.assertTrue(wolfPower.getPowerType().summon(wolf, wolfPower), "The attacking Stand must be summoned");
		var stand = wolfPower.getSummonedStandEntity();
		var id = power.getPowerType().getId();
		var reflects = new AtomicInteger();
		LifeformReflection.registerReflector(id, (creator, victim, attacker, source, amount) -> reflects.incrementAndGet() > 0);
		scene.onClose(() -> LifeformReflection.forget(id));
		float health = target.getHealth();
		target.hurt(target.damageSources().mobAttack(stand), 2.0F);
		helper.assertTrue(reflects.get() == 0 && target.getHealth() == health,
				"The bond's damage guard ran after its own Stand had dispatched reflection");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = AI)
	public static void switchingToStandOnlyImmediatelyReleasesMovementLookAndEngagement(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var pig = scene.mob(EntityType.PIG, scene.at(0, 0), false);
		var target = scene.mob(EntityType.ZOMBIE, scene.at(5, 0), false);
		helper.assertTrue(StandCombatControl.engage(pig, target, false, true) == StandCombatControl.Decision.APPROACH
				&& MobControl.current(pig, ControlSlot.MOVE) != null && MobControl.current(pig, ControlSlot.LOOK) != null,
				"The fixture must start with both Stand combat directives");
		MobStandAI.setCombat(pig, SETTER, MobStandAI.Combat.STAND_ONLY);
		helper.assertTrue(!StandCombatControl.isEngaged(pig) && MobControl.current(pig, ControlSlot.MOVE) == null
				&& MobControl.current(pig, ControlSlot.LOOK) == null, "Stand-only left a prior combat directive in place");
		MobStandAI.clear(pig, SETTER);
		helper.assertTrue(StandCombatControl.engage(pig, target, false, true) == StandCombatControl.Decision.APPROACH,
				"Returning to native combat retained the old engagement dwell");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = AI)
	public static void invalidStandTargetsDoNotMaskLaterSuppliersOrTheNativeTarget(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		var mob = scene.mob(EntityType.ZOMBIE, scene.at(0, 0), false);
		var nativeTarget = scene.mob(EntityType.COW, scene.at(4, 0), false);
		var supplied = scene.mob(EntityType.PIG, scene.at(-4, 0), false);
		var other = scene.level.getServer().getLevel(Level.NETHER);
		helper.assertTrue(other != null, "The fixture needs its other dimension");
		var foreign = EntityType.COW.create(other);
		Cow removed = new Cow(EntityType.COW, scene.level) {
			@Override
			public boolean isAlive() {
				return true;
			}
		};
		removed.discard();
		helper.assertTrue(foreign.isAlive() && removed.isAlive() && removed.isRemoved(), "The invalid targets must pass the old alive check");
		mob.setTarget(nativeTarget);
		MobStandAI.setTargetSupplier(mob, JojoMod.resLoc("review_self"), ignored -> mob);
		MobStandAI.setTargetSupplier(mob, JojoMod.resLoc("review_foreign"), ignored -> foreign);
		MobStandAI.setTargetSupplier(mob, JojoMod.resLoc("review_removed"), ignored -> removed);
		MobStandAI.setTargetSupplier(mob, SETTER, ignored -> supplied);
		helper.assertTrue(MobStandAI.target(mob) == supplied && mob.getTarget() == nativeTarget,
				"An invalid supplier masked the later valid attacker");
		MobStandAI.setTargetSupplier(mob, SETTER, null);
		helper.assertTrue(MobStandAI.target(mob) == nativeTarget, "Invalid suppliers masked the native target");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = ASSAULT)
	public static void thePanelRefusesStandAssaultWhenStandUseIsDenied(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var owner = scene.player("AssaultPanel", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var wolf = scene.mob(EntityType.WOLF, scene.at(2, 0), false);
		var stand = scene.mobStand(wolf, JojoMod.resLoc("crazy_diamond"));
		scene.lifeform(power, wolf);
		var target = scene.player("AssaultTarget", scene.at(6, 0));
		MobStandAI.setUse(wolf, SETTER, MobStandAI.Use.DENY);
		owner.recordPackets();
		ClFollowerPanelPacket.order(List.of(wolf.getUUID()), GoldExperienceOrders.STAND_ASSAULT.getId(),
				OrderParam.entity(target)).handle(owner);
		TrFollowerRosterPacket reply = owner.sent(TrFollowerRosterPacket.class).getLast();
		helper.assertTrue(reply.refused() && reply.notice() != null
				&& reply.notice().getContents() instanceof TranslatableContents text
				&& text.getKey().equals("jojo_ripples.order.refused.stand_use_denied") && !stand.isSummoned(),
				"The panel did not explain its refusal or it summoned a denied Stand");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = ASSAULT)
	public static void standAssaultCancelsUnderDenyWithoutSummoningOnTickOrResume(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		var owner = scene.player("AssaultOwner", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var wolf = scene.mob(EntityType.WOLF, scene.at(2, 0), false);
		var stand = scene.mobStand(wolf, JojoMod.resLoc("crazy_diamond"));
		scene.lifeform(power, wolf);
		var zombie = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
		var id = GoldExperienceOrders.STAND_ASSAULT.getId();
		helper.assertTrue(CreatureOrders.issue(owner, wolf, GoldExperienceOrders.STAND_ASSAULT.get(),
				OrderParam.entity(zombie)).isOrdered() && stand.isSummoned(), "Stand Assault must start under PASS");
		var state = CreatureOrderState.get(wolf);
		var saved = state.serializeNBT(scene.level.registryAccess());
		List<OrderEndReason> ended = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == wolf && event.getOrder().id().equals(id)) {
				ended.add(event.getReason());
			}
		});
		stand.getPowerType().forceUnsummon(wolf, stand);
		MobStandAI.setUse(wolf, SETTER, MobStandAI.Use.DENY);
		wolf.tickCount -= wolf.tickCount % 10;
		OrderEngine.tick(wolf);
		helper.assertTrue(!stand.isSummoned() && ended.equals(List.of(OrderEndReason.CANCELLED)),
				"DENY let a running Stand Assault continue or resummon");
		state.deserializeNBT(scene.level.registryAccess(), saved);
		OrderEngine.tick(wolf);
		helper.assertTrue(!stand.isSummoned() && ended.equals(List.of(OrderEndReason.CANCELLED, OrderEndReason.CANCELLED))
				&& !CreatureOrders.has(wolf, id), "A saved Stand Assault resumed and summoned under DENY");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_order_duration")
	public static void aPositiveScaledAutomaticOrderLastsAtLeastOneTick(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var owner = scene.player("TinyOrder", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var id = power.getPowerType().getId();
		var tuning = power.getPowerType().getTuning();
		JsonObject special = new JsonObject();
		special.addProperty(StandSpecials.GE_ORDER_FOLLOW_SECONDS.key(), 1);
		JsonObject config = new JsonObject();
		config.add(StandTuning.SPECIAL, special);
		tuning.applyConfig(config);
		LifeformTier.register(id, ignored -> new LifeformTier(16, 128, 1, 1, 1, 12, 0, 1, 0.01F));
		scene.onClose(() -> {
			tuning.restoreDefaults();
			LifeformTier.forget(id);
		});
		var cow = scene.mob(EntityType.COW, scene.at(2, 0), false);
		scene.lifeformBorn(power, cow, owner, GETransformationEntity.FollowTargetMode.TRACK, List.of());
		helper.assertTrue(StandSpecials.GE_ORDER_FOLLOW_SECONDS.ticks(power) == 20
				&& CreatureOrders.active(cow).stream().anyMatch(order -> order.id().equals(CoreOrders.FOLLOW.getId())
						&& order.implicit() && order.ticksTotal() == 1)
				&& GoldExperienceOrders.maxTicks(CoreOrders.CLEAR.getId(), power) == 0,
				"A positive scaled Follow rounded to zero or zero no longer means untimed");
		helper.succeed();
	}
}
