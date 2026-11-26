package rotp.core.gametest;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.api.control.MobBehaviorMode;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.TargetDirective;
import rotp.core.api.entity.MobAiPause;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * One controller per slot of a mob (MobControl): a directive holds the mob through its own panic and strolls and gives
 * them back when released; an order outranks a Stand's fighting; a pause of the mob's AI holds it without losing the
 * directive; a peaceful lease outranks a target directive; a path is asked for every ten ticks at most. Each scene with
 * live AI runs alone.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobControlArbiterGameTests {
	private static final ResourceLocation KEY = JojoMod.resLoc("mob_control_test");
	private static ControlledMobBehaviorLeases.Owner leaseOwner;

	private MobControlArbiterGameTests() {}

	@GameTest(template = "empty", batch = "jojo_ripples_mob_control_stay", timeoutTicks = 200)
	public static void aStayHoldsAHurtCowAndItsPanicComesBackAfter(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 115);
		Cow cow = scene.mob(EntityType.COW, scene.at(0, 0), true);
		Husk husk = scene.mob(EntityType.HUSK, scene.at(-8, 0), false);
		Vec3 point = cow.position();
		ControlHandle stay = MobControl.request(cow, ControlSlot.MOVE, ControlBand.ORDER,
				MoveDirective.to(point, 1.0D, 1.5D), KEY);
		helper.assertTrue(cow.hurt(scene.mobAttack(husk), 1.0F), "CREATURE premise: the cow was not hurt");
		double[] farthest = new double[1];
		AtomicBoolean panicked = new AtomicBoolean();
		helper.onEachTick(() -> {
			if (stay.isLive()) {
				farthest[0] = Math.max(farthest[0], horizontal(cow.position(), point));
			}
			else if (running(cow, PanicGoal.class)) {
				panicked.set(true);
			}
		});
		helper.runAtTickTime(100, () -> {
			helper.assertTrue(farthest[0] <= 3.0D,
					"CREATURE: a cow held by a directive ran " + farthest[0] + " blocks from its point in its panic");
			stay.release();
			helper.assertTrue(cow.hurt(scene.mobAttack(husk), 1.0F), "CREATURE premise: the cow was not hurt again");
		});
		helper.runAtTickTime(120, () -> {
			helper.assertTrue(panicked.get(), "CREATURE: the cow's own panic did not come back once released");
			helper.succeed();
		});
	}
	@GameTest(template = "empty", batch = "jojo_ripples_mob_control_bands", timeoutTicks = 180)
	public static void anOrderOutranksAStandsFighting(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 116);
		Cow cow = scene.mob(EntityType.COW, scene.at(0, 0), true);
		Vec3 start = scene.at(0, 0);
		Vec3 ordered = scene.at(7, 0);
		Vec3 fighting = scene.at(-7, 0);
		ControlHandle order = MobControl.request(cow, ControlSlot.MOVE, ControlBand.ORDER,
				MoveDirective.to(ordered, 1.0D, 1.0D), KEY);
		ControlHandle combat = MobControl.request(cow, ControlSlot.MOVE, ControlBand.STAND_COMBAT,
				MoveDirective.to(fighting, 1.0D, 1.0D), KEY);
		helper.assertTrue(order.isInCharge() && !combat.isInCharge()
				&& MobControl.currentBand(cow, ControlSlot.MOVE) == ControlBand.ORDER,
				"CREATURE: a Stand's fighting asked later outranks an order");
		helper.runAfterDelay(140, () -> {
			helper.assertTrue(cow.getX() > start.x + 3.0D,
					"CREATURE: the cow did not go where its order sent it: " + cow.position() + ", ticked " + cow.tickCount
							+ ", goals installed " + MobControl.isInstalled(cow));
			order.release();
			helper.assertTrue(combat.isInCharge(), "CREATURE: the Stand's fighting did not take over once the order ended");
			combat.release();
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_mob_control_pause", timeoutTicks = 240)
	public static void aPauseOfTheMobsAiHoldsItAndKeepsTheDirective(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 117);
		Cow cow = scene.mob(EntityType.COW, scene.at(0, 0), true);
		Vec3 start = cow.position();
		ControlHandle move = MobControl.request(cow, ControlSlot.MOVE, ControlBand.ORDER,
				MoveDirective.to(start.add(8.0D, 0.0D, 0.0D), 1.0D, 1.0D), KEY);
		helper.assertTrue(MobAiPause.pause(cow, 40), "CREATURE premise: the cow could not be paused");
		helper.runAtTickTime(30, () -> {
			helper.assertTrue(horizontal(cow.position(), start) < 0.5D,
					"CREATURE: a paused cow moved under a directive: " + cow.position());
			helper.assertTrue(move.isLive() && move.isInCharge(), "CREATURE: a pause of the cow's AI ended its directive");
		});
		helper.runAtTickTime(170, () -> {
			helper.assertTrue(cow.getX() > start.x + 3.0D,
					"CREATURE: the directive did not move the cow after its pause: " + cow.position());
			move.release();
			helper.succeed();
		});
	}
	@GameTest(template = "empty", batch = "jojo_ripples_mob_control_lease", timeoutTicks = 100)
	public static void aPeacefulLeaseOutranksATargetDirective(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 118);
		Husk husk = scene.mob(EntityType.HUSK, scene.at(0, 0), true);
		Pig pig = scene.mob(EntityType.PIG, scene.at(2, 0), false);
		// an invulnerable mob is no enemy to anybody (LivingEntity.canBeSeenAsEnemy): a tough one instead
		pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0D);
		pig.setHealth(1000.0F);
		ControlHandle target = MobControl.request(husk, ControlSlot.TARGET, ControlBand.ORDER, TargetDirective.of(pig), KEY);
		AtomicReference<ControlledMobBehaviorLeases.Lease> lease = new AtomicReference<>();
		scene.onClose(() -> {
			if (lease.get() != null) {
				leaseOwner().release(lease.get());
			}
		});
		helper.runAfterDelay(6, () -> {
			helper.assertTrue(husk.getTarget() == pig, "CREATURE premise: the target directive does not hold the pig");
			ControlledMobBehaviorLeases.AcquireResult acquired = leaseOwner().acquire(husk, MobBehaviorMode.PEACEFUL,
					UUID.randomUUID());
			helper.assertTrue(acquired.succeeded(), "CREATURE premise: no peaceful lease: " + acquired.status());
			lease.set(acquired.lease());
		});
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(husk.getTarget() == null, "CREATURE: a peaceful husk holds its directed target");
			helper.assertTrue(!coreTargetGoalRunning(husk),
					"CREATURE: the directive's target goal keeps running under a peaceful lease");
			leaseOwner().release(lease.get());
			lease.set(null);
		});
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(husk.getTarget() == pig, "CREATURE: the target directive did not come back after the lease");
			target.release();
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_mob_control_repath", timeoutTicks = 160)
	public static void aDirectiveAsksForAPathEveryTenTicksAtMost(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 119);
		Cow cow = scene.mob(EntityType.COW, scene.at(0, 0), true);
		ControlHandle move = MobControl.request(cow, ControlSlot.MOVE, ControlBand.ORDER,
				MoveDirective.to(cow.position().add(14.0D, 0.0D, 0.0D), 1.0D, 0.5D), KEY);
		helper.runAtTickTime(100, () -> {
			int repaths = move.repaths();
			helper.assertTrue(repaths >= 3 && repaths <= 11,
					"CREATURE: a directive asked for " + repaths + " paths in 100 ticks (one per 10 ticks at most)");
			move.release();
			helper.succeed();
		});
	}
	@GameTest(template = "empty", batch = "jojo_ripples_enrage_pig", timeoutTicks = 100)
	public static void enragedPigHitsAPlayerWithoutAttackDamage(GameTestHelper helper) {
		assertFallbackMelee(helper, 631, EntityType.PIG, 2.0F);
	}

	@GameTest(template = "empty", batch = "jojo_ripples_enrage_cow", timeoutTicks = 100)
	public static void enragedCowHitsAPlayerWithoutAttackDamage(GameTestHelper helper) {
		assertFallbackMelee(helper, 632, EntityType.COW, 3.0F);
	}

	@GameTest(template = "empty", batch = "jojo_ripples_enrage_chicken", timeoutTicks = 100)
	public static void enragedChickenHitsAPlayerWithoutAttackDamage(GameTestHelper helper) {
		assertFallbackMelee(helper, 633, EntityType.CHICKEN, 1.0F);
	}

	@GameTest(template = "empty", batch = "jojo_ripples_enrage_unload", timeoutTicks = 100)
	public static void enragedMobClearsOwnedTargetOnUnload(GameTestHelper helper) {
		assertEnrageCleanup(helper, 634, mob -> mob.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK));
	}

	@GameTest(template = "empty", batch = "jojo_ripples_enrage_death", timeoutTicks = 100)
	public static void enragedMobClearsOwnedTargetOnDeath(GameTestHelper helper) {
		assertEnrageCleanup(helper, 635, Mob::kill);
	}

	@GameTest(template = "empty", batch = "jojo_ripples_enrage_discard", timeoutTicks = 100)
	public static void enragedMobClearsOwnedTargetOnDiscard(GameTestHelper helper) {
		assertEnrageCleanup(helper, 636, Entity::discard);
	}

	private static void assertEnrageCleanup(GameTestHelper helper, int lane, Consumer<Mob> invalidate) {
		CreatureScene scene = CreatureScene.open(helper, lane);
		Cow cow = scene.mob(EntityType.COW, scene.at(0, 0), true);
		Pig target = scene.mob(EntityType.PIG, scene.at(2, 0), false);
		int originalGoals = cow.goalSelector.getAvailableGoals().size();
		int originalTargetGoals = cow.targetSelector.getAvailableGoals().size();
		UUID leaseId = UUID.randomUUID();
		ControlledMobBehaviorLeases.Owner owner = leaseOwner();
		ControlledMobBehaviorLeases.AcquireResult acquired = owner.acquire(cow, MobBehaviorMode.AGGRESSIVE_NEAREST_8, leaseId);
		helper.assertTrue(acquired.succeeded(), "CREATURE premise: no enrage lease: " + acquired.status());
		ControlledMobBehaviorLeases.Lease lease = acquired.lease();
		scene.onClose(() -> owner.release(lease));
		AtomicBoolean clearedAfterDetach = new AtomicBoolean();
		scene.listen(LivingChangeTargetEvent.class, event -> {
			if (event.getEntity() == cow && event.getNewAboutToBeSetTarget() == null && !lease.isActive()) {
				clearedAfterDetach.set(true);
			}
		});
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(cow.getTarget() == target, "CREATURE premise: the enraged cow has no target"))
				.thenExecute(() -> {
					invalidate.accept(cow);
					helper.assertTrue(!cow.isAlive(), "CREATURE premise: the enraged cow is still active");
					helper.assertTrue(clearedAfterDetach.get() && cow.getTarget() == null,
							"CREATURE: the cow's enrage lease was still active while clearing its target");
					helper.assertTrue(cow.goalSelector.getAvailableGoals().size() == originalGoals
									&& cow.targetSelector.getAvailableGoals().size() == originalTargetGoals,
							"CREATURE: the cow retained enrage goals after cleanup");
					ControlledMobBehaviorLeases.AcquireResult reused = owner.acquire(target, MobBehaviorMode.AGGRESSIVE_NEAREST_8, leaseId);
					helper.assertTrue(reused.status() == ControlledMobBehaviorLeases.AcquireStatus.ACQUIRED,
							"CREATURE: enrage cleanup retained the released lease ID: " + reused.status());
					owner.release(reused.lease());
				})
				.thenSucceed();
	}

	private static void assertFallbackMelee(GameTestHelper helper, int lane, EntityType<? extends Mob> type, float expected) {
		CreatureScene scene = CreatureScene.open(helper, lane);
		Mob attacker = scene.mob(type, scene.at(0, 0), true);
		var target = scene.player("EnrageTarget", scene.at(1, 0));
		float initialHealth = target.getHealth();
		helper.assertTrue(!attacker.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE),
				"CREATURE premise: fallback fixture already has ATTACK_DAMAGE: " + type);

		AtomicReference<Float> incoming = new AtomicReference<>();
		scene.listen(LivingIncomingDamageEvent.class, event -> {
			if (event.getEntity() != target || event.getSource().getEntity() != attacker) {
				return;
			}
			helper.assertTrue(event.getSource().is(DamageTypes.MOB_ATTACK)
							&& event.getSource().getDirectEntity() == attacker,
					"CREATURE: fallback did not use the vanilla mob attack source");
			incoming.compareAndSet(null, event.getOriginalAmount());
		});
		ControlledMobBehaviorLeases.AcquireResult acquired = leaseOwner().acquire(
				attacker, MobBehaviorMode.AGGRESSIVE_NEAREST_8, UUID.randomUUID());
		helper.assertTrue(acquired.succeeded(), "CREATURE premise: no enrage lease: " + acquired.status());
		scene.onClose(() -> leaseOwner().release(acquired.lease()));
		helper.succeedWhen(() -> {
			Float raw = incoming.get();
			helper.assertTrue(raw != null && raw == expected && target.getHealth() < initialHealth,
					"CREATURE: " + type + " did not land " + expected + " vanilla mob-attack damage on the player");
		});
	}

	private static synchronized ControlledMobBehaviorLeases.Owner leaseOwner() {
		if (leaseOwner == null) {
			leaseOwner = ControlledMobBehaviorLeases.register(JojoMod.resLoc("mob_control_test_lease"));
		}
		return leaseOwner;
	}

	private static boolean running(Mob mob, Class<?> goalType) {
		return mob.goalSelector.getAvailableGoals().stream()
				.anyMatch(goal -> goal.isRunning() && goalType.isInstance(goal.getGoal()));
	}

	private static boolean coreTargetGoalRunning(Mob mob) {
		return mob.targetSelector.getAvailableGoals().stream()
				.anyMatch(goal -> goal.isRunning() && MobControlState.isCoreGoal(goal.getGoal()));
	}

	static double horizontal(Vec3 a, Vec3 b) {
		double dx = a.x - b.x;
		double dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
