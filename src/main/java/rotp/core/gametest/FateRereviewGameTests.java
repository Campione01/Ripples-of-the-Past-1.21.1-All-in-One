package rotp.core.gametest;

import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.fate.AttackInstances;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.windcharge.BreezeWindCharge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The re-review of the fate's attack (EV-REREVIEW-EPITAPH3, R3-01 to R3-10, and the tests it found missing). Every dodge
 * or carry is armed at the end of the tick whose session offset is 10 ({@link #ARMED}).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateRereviewGameTests {
	private static final String BATCH = "jojo_ripples_fate_rereview_";
	private static final int ARMED = 10;

	private FateRereviewGameTests() {}

	// ---- R3-01: a blast a held shot sets off is part of that shot: its damage and its push are evaded

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "fireball")
	public static void aHeldFireballsBlastBehindHimNeitherHurtsNorPushesHim(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		noGriefing(scene);
		Zombie owner = scene.mob(EntityType.ZOMBIE, 9.5, 2.5);
		ServerPlayer near = scene.base.player(1.5, 2.0, 1.5);
		scene.unprotect(near);
		wallBehind(scene);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, owner.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		LargeFireball[] fireball = new LargeFireball[1];
		helper.runAfterDelay(12, () -> {
			Vec3 from = scene.spot(5.5, 2.5).add(0.0, 1.0, 0.0);
			fireball[0] = new LargeFireball(scene.level, owner, new Vec3(-1.0, 0.0, 0.0), 1);
			fireball[0].setPos(from.x, from.y, from.z);
			fireball[0].setDeltaMovement(-0.6, 0.0, 0.0);
			scene.level.addFreshEntity(fireball[0]);
		});
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(fireball[0].isRemoved() && near.getHealth() < 20.0F,
					"Fixture: the fireball blew up behind him, hurting the one beside him: " + near.getHealth());
			helper.assertTrue(scene.victim.getHealth() == 20.0F && scene.victim.getDeltaMovement().lengthSqr() < 1.0E-6,
					"the blast of the shot his dodge holds is evaded, damage and push: " + scene.victim.getHealth() + " "
							+ scene.victim.getDeltaMovement());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "wind_charge")
	public static void aHeldWindChargesBurstBehindHimDoesNotPushHim(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Breeze breeze = scene.mob(EntityType.BREEZE, 9.5, 2.5);
		ServerPlayer near = scene.base.player(1.5, 2.0, 1.5);
		scene.unprotect(near);
		wallBehind(scene);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, breeze.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		BreezeWindCharge[] charge = new BreezeWindCharge[1];
		helper.runAfterDelay(12, () -> {
			Vec3 from = scene.spot(5.5, 2.5).add(0.0, 1.0, 0.0);
			charge[0] = new BreezeWindCharge(breeze, scene.level);
			charge[0].setPos(from.x, from.y, from.z);
			charge[0].shoot(-1.0, 0.0, 0.0, 0.7F, 0.0F);
			scene.level.addFreshEntity(charge[0]);
		});
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(charge[0].isRemoved() && near.getDeltaMovement().lengthSqr() > 1.0E-4,
					"Fixture: the charge burst behind him and pushed the one beside him: " + near.getDeltaMovement());
			helper.assertTrue(scene.victim.getDeltaMovement().lengthSqr() < 1.0E-6,
					"the burst of the shot his dodge holds does not push him: " + scene.victim.getDeltaMovement());
			scene.finish();
		});
	}

	// ---- R3-02: one shot binds one dodge, the earliest armed of that attacker's

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "two_dodges")
	public static void twoDodgesOfOneAttackerTakeTwoShots(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Skeleton skeleton = scene.mob(EntityType.SKELETON, 6.5, 2.5);
		LedgerSession first = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, skeleton.getUUID(), 20, 40,
				FateAttackEvadedGameTests.cause()));
		LedgerSession second = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED + 4, skeleton.getUUID(), 20, 40,
				FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> scene.shoot(skeleton));
		helper.runAfterDelay(22, () -> scene.shoot(skeleton));
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && !scene.stuckIn(),
					"both arrows passed him, one dodge each: " + scene.victim.getHealth());
			helper.assertTrue(first.summary().applied() == 1 && second.summary().applied() == 1,
					"each dodge took one: " + first.summary() + " " + second.summary());
			scene.finish();
		});
	}

	// ---- R3-03: everything a caster adds in one tick is one cast: a real evoker's row of fangs

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "fang_row")
	public static void aRowOfFangsIsOneCast(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Evoker evoker = scene.mob(EntityType.EVOKER, 9.5, 2.5);
		evoker.setNoGravity(false);
		evoker.setTarget(scene.victim);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, evoker.getUUID(), 30, 0,
				FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> castFangs(helper, evoker));
		helper.runAfterDelay(50, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 1,
					"no fang of the row bit him: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "multishot")
	public static void aMultishotIsOneVolleyWhereverItsArrowsLeave(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Skeleton skeleton = scene.mob(EntityType.SKELETON, 6.5, 2.5);
		skeleton.setTarget(scene.victim);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, skeleton.getUUID(), 20, 40, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> {
			// three arrows of one shot, leaving from places more than a block apart
			scene.shootFrom(skeleton, scene.victim, scene.spot(6.5, 0.5));
			scene.shootFrom(skeleton, scene.victim, scene.spot(6.5, 2.5));
			scene.shootFrom(skeleton, scene.victim, scene.spot(6.5, 4.5));
		});
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && !scene.stuckIn(), "one volley, one dodge: no arrow of it hit him: "
					+ scene.victim.getHealth());
			scene.finish();
		});
	}

	// ---- R3-04: a lingering cloud of a held potion is evaded for its whole life, by him alone

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "lingering")
	public static void aHeldPotionsCloudSparesHimForItsWholeLife(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Witch witch = scene.mob(EntityType.WITCH, 8.5, 2.5);
		witch.setTarget(scene.victim);
		ServerPlayer other = scene.base.player(1.5, 2.0, 4.5);
		scene.unprotect(other);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, witch.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(12, () -> {
			ThrownPotion potion = new ThrownPotion(scene.level, witch);
			potion.setItem(PotionContents.createItemStack(Items.LINGERING_POTION, Potions.POISON));
			Vec3 at = scene.spot(1.5, 3.5).add(0.0, 0.4, 0.0);
			potion.setPos(at.x, at.y, at.z);
			potion.setDeltaMovement(0.0, -0.8, 0.0);
			scene.level.addFreshEntity(potion);
		});
		helper.runAfterDelay(70, () -> {
			List<AreaEffectCloud> clouds = scene.level.getEntitiesOfClass(AreaEffectCloud.class, scene.victim.getBoundingBox().inflate(6.0));
			helper.assertTrue(!clouds.isEmpty() && other.hasEffect(MobEffects.POISON),
					"Fixture: the cloud lingers and poisons the one beside him: " + clouds.size());
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.POISON), "the held potion's cloud spares him as long as it lasts");
			clouds.forEach(AreaEffectCloud::discard);
			scene.finish();
		});
	}

	// ---- R3-05: a spent dodge is never armed again: a shot that breaks in its first tick

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "first_tick")
	public static void aShotThatBreaksInItsFirstTickSpendsTheDodge(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Witch witch = scene.mob(EntityType.WITCH, 3.5, 2.5);
		witch.setTarget(scene.victim);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, witch.getUUID(), 30, 40,
				FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> {
			ThrownPotion potion = new ThrownPotion(scene.level, witch);
			potion.setItem(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRONG_POISON));
			Vec3 at = scene.spot(1.5, 2.5).add(0.0, 0.3, 0.0);
			potion.setPos(at.x, at.y, at.z);
			potion.setDeltaMovement(0.0, -1.0, 0.0);
			scene.level.addFreshEntity(potion);
			// it breaks on the floor before the tick's end, in the tick it was thrown
			potion.tick();
			helper.assertTrue(potion.isRemoved() && !scene.victim.hasEffect(MobEffects.POISON), "Fixture: the potion broke, evaded");
		});
		helper.runAfterDelay(18, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(witch), 4.0F));
		helper.runAfterDelay(19, () -> {
			helper.assertTrue(scene.victim.getHealth() == 16.0F && fate.summary().applied() == 1,
					"the dodge went on the potion: the witch's blow lands: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	// ---- R3-06: a carry is delivered only when the outcome after every listener is the fated one

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "lessened")
	public static void aLessenedBlowLeavesTheCarryForTheNext(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		boolean[] halve = {true};
		// a protection after fate's (Diver Down's halving, LOW): what fate set is lessened
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (halve[0] && event.getEntity() == scene.victim) {
				event.setNewDamage(event.getNewDamage() / 2.0F);
			}
		});
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 14.0F && fate.summary().applied() == 0 && fate.running(),
					"a halved fated blow is not the fated result: it waits: " + scene.victim.getHealth() + " " + fate.summary());
			halve[0] = false;
			scene.victim.invulnerableTime = 0;
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F && fate.summary().applied() == 1,
					"the next blow brings him to it: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "survived")
	public static void aFatedDeathHeSurvivesLeavesNoTotemUnanswered(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Pig pig = scene.mob(EntityType.PIG, 1.5, 3.5);
		pig.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		LedgerSession fate = scene.apply(SettledNode.death(pig.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30));
		boolean[] halve = {true};
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (halve[0] && event.getEntity() == pig) {
				halve[0] = false;
				event.setNewDamage(event.getNewDamage() / 2.0F);
			}
		});
		helper.runAfterDelay(15, () -> {
			pig.invulnerableTime = 0;
			pig.hurt(scene.level.damageSources().mobAttack(zombie), 2.0F);
			helper.assertTrue(pig.isAlive() && fate.summary().applied() == 0, "Fixture: the halved fated death left him alive, waiting: "
					+ pig.getHealth() + " " + fate.summary());
			// another killing blow in the same tick, no fate's: his totem answers it as ever
			pig.invulnerableTime = 0;
			pig.hurt(scene.level.damageSources().generic(), 100.0F);
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(pig.isAlive() && !pig.getMainHandItem().is(Items.TOTEM_OF_UNDYING),
					"the totem answered the next killing blow: alive " + pig.isAlive() + ", hand " + pig.getMainHandItem());
			scene.finish();
		});
	}

	// ---- R3-07: the hurt cooldown a carried blow leaves is the fated amount

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "cooldown")
	public static void aCarriedBlowsCooldownIsTheFatedAmount(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Skeleton skeleton = scene.mob(EntityType.SKELETON, 3.5, 3.5);
		scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 3.0F));
		helper.runAfterDelay(19, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "Fixture: the fated 12 was dealt: " + scene.victim.getHealth());
			// within the cooldown: a blow of 5 is less than the fated 12 and does nothing, as in the foreseen room
			scene.victim.hurt(scene.level.damageSources().mobAttack(skeleton), 5.0F);
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "the cooldown is the fated amount's: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	// ---- R3-08: an attacker who cannot strike does not

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "spectator")
	public static void aSpectatorAttackerDealsNoFallback(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		var server = scene.level.getServer();
		boolean pvp = server.isPvpAllowed();
		scene.base.afterTest(() -> server.setPvpAllowed(pvp));
		server.setPvpAllowed(true);
		ServerPlayer attacker = scene.base.player(3.5, 2.0, 2.5);
		attacker.setGameMode(GameType.SURVIVAL);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(attacker.getUUID(), 30));
		helper.runAfterDelay(12, () -> attacker.setGameMode(GameType.SPECTATOR));
		scene.base.when(() -> fate.offset() >= ARMED + 32, 70, "past the window's end", () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().voided() == 1,
					"a spectator strikes nobody: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 160, batch = GameTestBatches.HELD_TIME_STOP_FATE_ATTACKER)
	public static void anAttackerHeldInAStopPausesTheFallback(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		// far enough to stand in a chunk of his own, near enough to be within his follow range
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 34.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		GameTestTimeStops.Held[] held = new GameTestTimeStops.Held[1];
		scene.base.when(() -> fate.offset() >= ARMED + 25, 60, "five ticks before the window's end", () -> {
			held[0] = GameTestTimeStops.hold(helper, new net.minecraft.world.level.ChunkPos(zombie.blockPosition()), 1, 400);
			helper.assertTrue(rotp.core.subsystems.timestop.TimeStopState.shouldFreezeOnServer(zombie)
					&& !rotp.core.subsystems.timestop.TimeStopState.shouldFreezeOnServer(scene.victim),
					"Fixture: the stop holds the zombie, not him");
			helper.runAfterDelay(15, () -> {
				helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.running(),
						"the attacker held: his window waits past its nominal end: " + scene.victim.getHealth());
				release(held);
				helper.runAfterDelay(10, () -> {
					helper.assertTrue(scene.victim.getHealth() == 8.0F, "after the stop the window runs out and he deals it");
					scene.finish();
				});
			});
		});
	}

	// ---- a time stop over a dodge window: the window waits for him

	@GameTest(template = "empty", timeoutTicks = 160, batch = GameTestBatches.HELD_TIME_STOP_FATE_DODGE)
	public static void aTimeStopHoldingHimPausesTheDodgeWindow(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, zombie.getUUID(), 20, 0,
				FateAttackEvadedGameTests.cause()));
		GameTestTimeStops.Held[] held = new GameTestTimeStops.Held[1];
		scene.base.when(() -> fate.offset() >= ARMED + 15, 60, "five ticks before the dodge's end", () -> {
			held[0] = GameTestTimeStops.hold(helper, new net.minecraft.world.level.ChunkPos(scene.victim.blockPosition()), 1, 400);
			helper.runAfterDelay(15, () -> {
				helper.assertTrue(fate.running() && fate.summary().voided() == 0, "held: the dodge waits: " + fate.summary());
				release(held);
				helper.runAfterDelay(2, () -> {
					scene.victim.invulnerableTime = 0;
					scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 4.0F);
					helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 1,
							"after the stop the rest of the window evades the blow: " + scene.victim.getHealth());
					scene.finish();
				});
			});
		});
	}

	// ---- R3-09: the barriers a server passed are counted, for a prediction to stamp at its press

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH + "barrier_epoch")
	public static void aBarrierMovesTheEpoch(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		int before = FateLedger.barrierEpoch(server);
		WorldHistory.barrier(server, JojoMod.resLoc("gametest_epoch"));
		helper.assertTrue(FateLedger.barrierEpoch(server) == before + 1, "a barrier moves the epoch by one: " + before + " "
				+ FateLedger.barrierEpoch(server));
		helper.succeed();
	}

	// ---- R3-10: what an attack scope or a cloud left behind does not outlive its tick or its fates

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "cloud_forgotten")
	public static void aCloudThatOutlivesItsFateIsForgotten(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Witch witch = scene.mob(EntityType.WITCH, 8.5, 2.5);
		witch.setTarget(scene.victim);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, witch.getUUID(), 30, 40,
				FateAttackEvadedGameTests.cause()));
		int before = AttackInstances.trackedClouds();
		helper.runAfterDelay(12, () -> {
			ThrownPotion potion = new ThrownPotion(scene.level, witch);
			potion.setItem(PotionContents.createItemStack(Items.LINGERING_POTION, Potions.POISON));
			Vec3 at = scene.spot(1.5, 5.5).add(0.0, 0.4, 0.0);
			potion.setPos(at.x, at.y, at.z);
			potion.setDeltaMovement(0.0, -0.8, 0.0);
			scene.level.addFreshEntity(potion);
		});
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(AttackInstances.trackedClouds() == before + 1, "Fixture: the cloud is known as the potion's");
			// every fate ends; then the cloud
			fate.end(JojoMod.resLoc("gametest_over"));
		});
		helper.runAfterDelay(22, () -> {
			scene.level.getEntitiesOfClass(AreaEffectCloud.class, scene.victim.getBoundingBox().inflate(8.0)).forEach(AreaEffectCloud::discard);
		});
		helper.runAfterDelay(23, () -> {
			helper.assertTrue(AttackInstances.trackedClouds() == before, "the cloud gone, it is forgotten: " + AttackInstances.trackedClouds());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "scope_left_open")
	public static void aScopeLeftOpenClosesAtTheTicksEnd(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, zombie.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		FateLedger.AttackScope[] leaked = new FateLedger.AttackScope[1];
		scene.base.afterTest(() -> {
			if (leaked[0] != null) {
				leaked[0].close();
			}
		});
		// a scope an exception left open (it is closed by nobody)
		helper.runAfterDelay(12, () -> leaked[0] = FateLedger.attackInstance());
		helper.runAfterDelay(15, () -> {
			scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 4.0F);
			scene.victim.invulnerableTime = 0;
			scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 4.0F);
			helper.assertTrue(scene.victim.getHealth() == 16.0F,
					"two blows are two attacks, whatever was left open ticks ago: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	// ---- EP3-06: a shooter logged out, or in another level, and a Stand's shot

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "shooter_logged_out")
	public static void aShotOfAShooterWhoLoggedOutIsStillHis(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		ServerPlayer shooter = scene.base.player(9.5, 2.0, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(5, () -> {
			scene.shootAtSpeed(shooter, scene.victim, 1.0F);
			scene.level.getServer().getPlayerList().remove(shooter);
		});
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && !scene.stuckIn(), "his shot passed after he logged out: "
					+ scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "shooter_elsewhere")
	public static void aShotOfAShooterInAnotherLevelIsStillHis(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		ServerPlayer shooter = scene.base.player(9.5, 2.0, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		ServerLevel nether = scene.level.getServer().getLevel(Level.NETHER);
		helper.runAfterDelay(5, () -> {
			scene.shootAtSpeed(shooter, scene.victim, 1.0F);
			helper.assertTrue(nether != null, "Fixture: the Nether");
			shooter.teleportTo(nether, 0.5, 120.0, 0.5, 0.0F, 0.0F);
		});
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && !scene.stuckIn(), "his shot passed after he left the level: "
					+ scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "stand_shot")
	public static void aShotOfHisStandIsHis(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = scene.spot(9.5, 2.5);
		user.moveTo(at.x, at.y, at.z, 90.0F, 0.0F);
		helper.assertTrue(scene.level.addFreshEntity(user), "Fixture: the Stand user");
		scene.afterwards(user);
		var type = rotp.core.core.JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		var power = rotp.core.powersystem.PowerClass.STAND.attachGet(user);
		helper.assertTrue(type != null && rotp.core.api.stand.StandPowerTransitions.insert(power,
				new rotp.core.powersystem.standpower.StandInstance(type)).status() == rotp.core.api.stand.StandPowerTransitions.Status.APPLIED
				&& type.summon(user, power), "Fixture: Star Platinum out");
		var stand = power.getSummonedStandEntity();
		scene.cleanups.add(() -> {
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
		});
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, user.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> scene.shootAtSpeed(stand, scene.victim, 1.6F));
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && !scene.stuckIn(), "the shot his Stand loosed is his: "
					+ scene.victim.getHealth());
			scene.finish();
		});
	}

	// ---- fixtures

	private static void castFangs(GameTestHelper helper, Evoker evoker) {
		try {
			// the evoker's own spell, as its goal casts it: sixteen fangs in a row toward its target, in one tick
			Class<?> spell = Class.forName("net.minecraft.world.entity.monster.Evoker$EvokerAttackSpellGoal");
			var make = spell.getDeclaredConstructor(Evoker.class);
			make.setAccessible(true);
			Object goal = make.newInstance(evoker);
			var cast = spell.getDeclaredMethod("performSpellCasting");
			cast.setAccessible(true);
			cast.invoke(goal);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not cast the evoker's fangs", error);
		}
	}

	private static void release(GameTestTimeStops.Held[] held) {
		if (held[0] != null) {
			held[0].release();
			held[0] = null;
		}
	}

	private static void noGriefing(FateAttackEvadedGameTests.Scene scene) {
		GameRules.BooleanValue rule = scene.level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
		boolean was = rule.get();
		scene.base.afterTest(() -> rule.set(was, scene.level.getServer()));
		rule.set(false, scene.level.getServer());
	}

	// a wall a block behind him (west), from the floor up
	private static void wallBehind(FateAttackEvadedGameTests.Scene scene) {
		for (int y = 2; y <= 4; y++) {
			for (int z = 0; z <= 5; z++) {
				BlockPos pos = scene.base.at(0, y, z);
				scene.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
			}
		}
	}

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}

	@SuppressWarnings("unused")
	private static final Class<?>[] KEPT = {Arrow.class, ApplyRequest.class};
}
