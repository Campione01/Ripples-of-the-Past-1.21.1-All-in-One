package rotp.core.gametest;

import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.fate.FateRuntime;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The owner's rule (2026-11-22): a vision of fate leaves its subject at least as well off as he would be without it. A
 * carried injury is a cap on the harm of the one attack that takes it, never a debt: that attack deals at most the damage
 * the vision recorded and never more than it would deal by itself; with no attack nothing happens; a carried death changes
 * nothing. Every carry is armed at the end of the tick whose session offset is 10 ({@link #ARMED}).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateCapGameTests {
	private static final String BATCH = "jojo_ripples_fate_cap_";
	private static final int ARMED = 10;
	/** The damage the vision recorded for the blow: 12 (from 20 to 8). */
	private static final float RECORDED = 12.0F;

	private FateCapGameTests() {}

	private static SettledNode capped(FateAttackEvadedGameTests.Scene scene, Zombie zombie) {
		return FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30, RECORDED);
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "below")
	public static void aBlowBelowTheCapDealsWhatItDeals(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(capped(scene, zombie));
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 3.0F));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 17.0F && fate.summary().applied() == 1,
					"never more than the blow would deal by itself: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "above")
	public static void aBlowAboveTheCapDealsTheRecordedDamage(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(capped(scene, zombie));
		float[] seenLast = {-1.0F};
		// a listener after fate that acts on the outcome (Bites the Dust's hold, LOWEST) sees the capped amount
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (event.getEntity() == scene.victim) {
				seenLast[0] = event.getNewDamage();
			}
		});
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F && seenLast[0] == RECORDED,
					"the blow deals the recorded 12 at most, and the hold sees 12: " + scene.victim.getHealth() + " " + seenLast[0]);
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "lessened")
	public static void whatLessensTheBlowLessensItFurther(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Zombie other = scene.mob(EntityType.ZOMBIE, 2.5, 3.5);
		Pig pig = scene.mob(EntityType.PIG, 0.5, 3.5);
		scene.apply(capped(scene, zombie));
		scene.apply(SettledNode.injury(pig.getUUID(), ARMED, 6.0F, 10.0F, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(other.getUUID(), 30, 4.0F));
		// a protection before fate's (C-Moon's side, HIGH) and one after it (Diver Down's halving, LOWEST here)
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.HIGH, event -> {
			if (event.getEntity() == pig) {
				event.setNewDamage(event.getNewDamage() / 4.0F);
			}
		});
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (event.getEntity() == scene.victim) {
				event.setNewDamage(event.getNewDamage() / 2.0F);
			}
		});
		helper.runAfterDelay(15, () -> {
			scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F);
			pig.hurt(scene.level.damageSources().mobAttack(other), 8.0F);
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 14.0F, "capped to 12, then halved after: " + scene.victim.getHealth());
			helper.assertTrue(pig.getHealth() == 8.0F, "lessened before to 2, under its cap of 4: 2 dealt: " + pig.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "taken")
	public static void aBlowStoppedOrBlockedStillTakesTheCarry(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(capped(scene, zombie));
		boolean[] cancel = {true};
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (cancel[0] && event.getEntity() == scene.victim) {
				event.setCanceled(true);
			}
		});
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 1,
					"the stopped blow was the attack: it took the carry at nothing: " + fate.summary());
			cancel[0] = false;
			scene.victim.invulnerableTime = 0;
			scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 15.0F);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(scene.victim.getHealth() == 5.0F, "the next blow is as it is: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 90, batch = BATCH + "no_attack")
	public static void withNoAttackNothingHappens(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(capped(scene, zombie));
		scene.base.when(() -> fate.offset() >= ARMED + 32, 70, "past the window's end", () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().voided() == 1 && zombie.isAlive(),
					"the attacker there and no attack: no blow at the window's end: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "two_parts")
	public static void anAttackOfTwoPartsIsCappedTogether(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		scene.apply(capped(scene, zombie));
		helper.runAfterDelay(15, () -> {
			// Bites the Dust's blast: an explosion part, then a piercing part past the cooldown, as one attack
			try (FateLedger.AttackScope blast = FateLedger.attackInstance()) {
				scene.victim.hurt(scene.level.damageSources().explosion(zombie, zombie), 8.0F);
				scene.victim.invulnerableTime = 0;
				scene.victim.hurt(scene.level.damageSources().indirectMagic(zombie, zombie), 8.0F);
			}
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "8 and then 4 more: 12 in all: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "totem")
	public static void aTotemAnswersAsWithoutAVision(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Pig cappedHigh = scene.mob(EntityType.PIG, 0.5, 3.5);
		Pig marked = scene.mob(EntityType.PIG, 1.5, 3.5);
		cappedHigh.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		// a cap as high as the killing blow: the blow kills as it would, and his totem answers as it would
		scene.apply(SettledNode.injury(cappedHigh.getUUID(), ARMED, 1.0F, 10.0F, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30, 30.0F));
		// an effect marked carried changes nothing: no fated effect comes with the blow
		CompoundTag poison = new CompoundTag();
		poison.putString("Effect", "minecraft:poison");
		poison.putInt("Amplifier", 2);
		poison.putInt("Duration", 100);
		poison.putUUID(FateKinds.CARRIED_BY, zombie.getUUID());
		poison.putInt(FateKinds.WINDOW, 30);
		LedgerSession effect = scene.apply(new SettledNode(marked.getUUID(), FateKinds.EFFECT_GAINED, ARMED, poison,
				FateAttackEvadedGameTests.cause(), false));
		helper.runAfterDelay(15, () -> {
			cappedHigh.invulnerableTime = 0;
			cappedHigh.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F);
			marked.invulnerableTime = 0;
			marked.hurt(scene.level.damageSources().mobAttack(zombie), 1.0F);
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(cappedHigh.isAlive() && !cappedHigh.getMainHandItem().is(Items.TOTEM_OF_UNDYING),
					"the totem answered the killing blow as ever: alive " + cappedHigh.isAlive() + ", hand " + cappedHigh.getMainHandItem());
			helper.assertTrue(effect.summary().voided() == 1 && !marked.hasEffect(net.minecraft.world.effect.MobEffects.POISON),
					"a carried effect is void, nothing given: " + effect.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "cooldown")
	public static void aCappedBlowsCooldownIsTheCappedAmount(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Skeleton skeleton = scene.mob(EntityType.SKELETON, 3.5, 3.5);
		scene.apply(capped(scene, zombie));
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F));
		helper.runAfterDelay(19, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "Fixture: capped to 12: " + scene.victim.getHealth());
			// within the cooldown a blow deals what it has beyond the 12 dealt, as beyond any blow of 12
			scene.victim.hurt(scene.level.damageSources().mobAttack(skeleton), 15.0F);
			helper.assertTrue(scene.victim.getHealth() == 5.0F, "the cooldown is the capped amount's: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "edge")
	public static void theCapHoldsThroughItsWindowsLastTickAndNoFurther(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie lastTick = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Zombie late = scene.mob(EntityType.ZOMBIE, 2.5, 3.5);
		var second = scene.base.player(1.5, 2.0, 4.5);
		scene.unprotect(second);
		LedgerSession onTime = scene.apply(capped(scene, lastTick));
		LedgerSession tooLate = scene.apply(SettledNode.injury(second.getUUID(), ARMED, 8.0F, 20.0F,
				FateAttackEvadedGameTests.cause(), false).carriedBy(late.getUUID(), 30, RECORDED));
		// the window's last tick is offset 40: a blow then is capped; one at 41 is not
		scene.base.when(() -> onTime.offset() >= ARMED + 30, 80, "the window's last tick", () -> {
			scene.victim.hurt(scene.level.damageSources().mobAttack(lastTick), 30.0F);
			helper.runAfterDelay(1, () -> {
				second.hurt(scene.level.damageSources().mobAttack(late), 15.0F);
				helper.assertTrue(scene.victim.getHealth() == 8.0F && onTime.summary().applied() == 1,
						"at the last tick: capped: " + scene.victim.getHealth());
				helper.assertTrue(second.getHealth() == 5.0F && tooLate.summary().voided() == 1,
						"after it: the blow as it is: " + second.getHealth() + " " + tooLate.summary());
				scene.finish();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 120, batch = GameTestBatches.HELD_TIME_STOP_FATE_WINDOW)
	public static void aTimeStopHoldingHimKeepsTheCapPastItsEnd(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 3.5, 2.5);
		LedgerSession fate = scene.apply(capped(scene, zombie));
		GameTestTimeStops.Held[] held = new GameTestTimeStops.Held[1];
		scene.base.when(() -> fate.offset() >= ARMED + 25, 60, "five ticks before the window's end", () -> {
			held[0] = GameTestTimeStops.hold(helper, new net.minecraft.world.level.ChunkPos(scene.victim.blockPosition()), 1, 400);
			helper.runAfterDelay(15, () -> {
				held[0].release();
				helper.runAfterDelay(2, () -> {
					// past the nominal end, within what the stop held back
					scene.victim.invulnerableTime = 0;
					scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F);
					helper.assertTrue(scene.victim.getHealth() == 8.0F && fate.summary().applied() == 1,
							"held by the stop, his window waited: the blow is capped: " + scene.victim.getHealth());
					scene.finish();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "thread")
	public static void onlyTheServerThreadTakesACarry(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		scene.apply(capped(scene, zombie));
		helper.runAfterDelay(14, () -> {
			boolean[] evaded = {true};
			Thread other = new Thread(() -> evaded[0] = FateRuntime.evadesIncoming(scene.victim,
					new DamageContainer(scene.level.damageSources().mobAttack(zombie), 30.0F)), "fate-gametest-other-thread");
			other.start();
			try {
				other.join(5000);
			}
			catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			helper.assertTrue(!evaded[0], "another thread is told nothing");
		});
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "the carry was left for the server's own blow: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	// NH-11: an evaded blow is no contact (no damage, no Thorns), but he was attacked: whoever reads by whom (his wolf's
	// OwnerHurtByTargetGoal) knows, as without the vision.
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "attacker_known")
	public static void anEvadedBlowStillNamesItsAttacker(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		ItemStack armour = new ItemStack(Items.IRON_CHESTPLATE);
		armour.enchant(scene.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
				.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.THORNS), 3);
		scene.victim.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, armour);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, zombie.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.getLastHurtByMob() == null, "Fixture: nobody attacked him yet");
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F, "Fixture: the blow was evaded: " + scene.victim.getHealth());
			helper.assertTrue(scene.victim.getLastHurtByMob() == zombie && scene.victim.getLastHurtByMobTimestamp() > 0,
					"the evaded blow names its attacker: " + scene.victim.getLastHurtByMob());
			helper.assertTrue(zombie.getLastHurtByMob() == null, "no contact, no Thorns: " + zombie.getLastHurtByMob());
			scene.finish();
		});
	}

	// R4-04: a player's evaded blow leaves the kill credit hurt() leaves, for 100 ticks, not for the victim's age
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "credit")
	public static void anEvadedPlayersBlowLeavesTheCreditForAHundredTicks(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		var server = scene.level.getServer();
		boolean pvp = server.isPvpAllowed();
		scene.base.afterTest(() -> server.setPvpAllowed(pvp));
		server.setPvpAllowed(true);
		net.minecraft.server.level.ServerPlayer attacker = scene.base.player(3.5, 2.0, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, attacker.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().playerAttack(attacker), 4.0F));
		helper.runAfterDelay(16, () -> {
			var credit = (rotp.core.mixin.fate.LivingEntityKillCreditFateAccessor) scene.victim;
			helper.assertTrue(scene.victim.getHealth() == 20.0F && scene.victim.getLastHurtByMob() == attacker,
					"Fixture: the blow was evaded and names its attacker: " + scene.victim.getHealth());
			// one tick of the countdown has passed since the blow
			int left = credit.rotp$getLastHurtByPlayerTime();
			helper.assertTrue(left >= 98 && left <= 100, "the credit runs " + left + " ticks, not 100 as hurt() leaves it");
			scene.finish();
		});
	}

	// R4-04: a tamed wolf's evaded blow credits its owning player for 100 ticks, as hurt() does; and a player's evaded blow
	// that would anger nobody (NO_ANGER) still leaves his credit
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "credit_owner")
	public static void anEvadedBlowCreditsAsHurtDoes(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		var server = scene.level.getServer();
		boolean pvp = server.isPvpAllowed();
		scene.base.afterTest(() -> server.setPvpAllowed(pvp));
		server.setPvpAllowed(true);
		net.minecraft.server.level.ServerPlayer owner = scene.base.player(4.5, 2.0, 4.5);
		net.minecraft.world.entity.animal.Wolf wolf = scene.mob(EntityType.WOLF, 2.5, 2.5);
		wolf.tame(owner);
		net.minecraft.server.level.ServerPlayer quiet = scene.base.player(3.5, 2.0, 1.5);
		Pig pig = scene.mob(EntityType.PIG, 0.5, 4.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, wolf.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		scene.apply(SettledNode.evaded(pig.getUUID(), ARMED, quiet.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		// a blow of his that angers nobody (NO_ANGER)
		net.minecraft.world.damagesource.DamageSource unangering = scene.level.damageSources().noAggroMobAttack(quiet);
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(unangering.is(net.minecraft.tags.DamageTypeTags.NO_ANGER), "Fixture: the blow angers nobody");
			scene.victim.hurt(scene.level.damageSources().mobAttack(wolf), 4.0F);
			pig.hurt(unangering, 4.0F);
		});
		helper.runAfterDelay(16, () -> {
			var victim = (rotp.core.mixin.fate.LivingEntityKillCreditFateAccessor) scene.victim;
			helper.assertTrue(scene.victim.getHealth() == 20.0F && scene.victim.getKillCredit() == owner
					&& victim.rotp$getLastHurtByPlayerTime() >= 98, "the wolf's evaded blow does not credit its owner: credit "
							+ scene.victim.getKillCredit() + ", " + victim.rotp$getLastHurtByPlayerTime() + " ticks");
			var credited = (rotp.core.mixin.fate.LivingEntityKillCreditFateAccessor) pig;
			helper.assertTrue(pig.getHealth() == pig.getMaxHealth() && pig.getLastHurtByMob() == null
					&& credited.rotp$getLastHurtByPlayerTime() >= 98, "a player's evaded blow that angers nobody left no credit: "
							+ credited.rotp$getLastHurtByPlayerTime() + ", anger at " + pig.getLastHurtByMob());
			scene.finish();
		});
	}

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}
}
