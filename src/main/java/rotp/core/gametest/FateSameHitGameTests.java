package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.fate.LedgerSession;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.fate.FateDamageSource;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * One attack that an add-on deals in several hurts and declares with {@link FateLedger#attackInstance()} (Bites the Dust's
 * blast: an explosion that injures, then a killing part) is recorded as an injury and a death that are one hit, marked with
 * {@link FateKinds#HIT}. When that death comes due and an answer avoids it ({@link FateDamageSource#avoid()}), the hit did not
 * land: its injuries are void with it, so nothing of the hit is left on the subject, shown, or recorded for the next loop to
 * fate again. An injury that is not of the hit (one that comes alone, at another tick, of another attack or of none that was
 * declared) is brought about as before.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateSameHitGameTests {
	private static final String BATCH = "jojo_ripples_fate_hit_";
	private static final int ARMED = 10;
	private static final float MAX = 20.0F;
	private static final ResourceLocation PICTURE = JojoMod.resLoc("gametest_hit_picture");
	private static final ResourceLocation OVER = JojoMod.resLoc("gametest_hit_over");
	/** Who the test's cause visual was shown for, in order. */
	private static final List<UUID> SHOWN = new ArrayList<>();

	static {
		FateLedger.registerCauseVisual(PICTURE, (subject, node) -> SHOWN.add(subject.getUUID()));
	}

	private FateSameHitGameTests() {}

	// ---- the hit as it is recorded and then fated again

	// The whole path of the defect: a blast of two parts is recorded as it is dealt, the loop is rewound, the ledger comes due on
	// the same player, whose answer avoids the killing part, and the loop that comes after it is made of what this one recorded.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "recorded")
	public static void anInjuryOfTheAttackOfAnAvoidedFatedDeathIsAvoidedWithItAndTheNextLoopFatesNeither(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Zombie attacker = scene.mob(EntityType.ZOMBIE, 4.5, 2.5);
		List<LivingEntity> asked = answer(scene, 1, scene.victim);
		LedgerRecording first = record(scene, "recorded_first");
		LedgerRecording[] second = new LedgerRecording[1];
		LedgerSession[] sessions = new LedgerSession[2];
		Ledger[] ledgers = new Ledger[2];
		helper.runAfterDelay(ARMED, () -> {
			blast(scene, attacker, scene.victim);
			float injured = scene.victim.getHealth();
			helper.assertTrue(injured < MAX && injured > 1.0F, "Fixture: the explosion part of the blast injured him: " + injured);
			// the rewind: he is whole again, and what befell him is the ledger; the loop after it records what it brings about
			scene.victim.setHealth(MAX);
			ledgers[0] = first.cut();
			first.close();
			helper.assertTrue(harm(ledgers[0], scene.victim.getUUID()).size() == 2,
					"Fixture: the blast was recorded as an injury and a death: " + ledgers[0].nodes());
			second[0] = record(scene, "recorded_second");
			SHOWN.clear();
			sessions[0] = apply(scene, ledgers[0]);
		});
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(asked.size() == 1, "Fixture: the fated death reached the answer once: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"The injury of the hit whose fated death an answer avoided was brought about: health " + scene.victim.getHealth());
			helper.assertTrue(!sessions[0].running() && sessions[0].summary().applied() == 0 && sessions[0].summary().voided() == 2,
					"The injury and the death of the avoided hit were not both counted as void: " + sessions[0].summary());
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 0, "The cause of an avoided hit was shown: " + SHOWN);
			ledgers[1] = second[0].cut();
			helper.assertTrue(harm(ledgers[1], scene.victim.getUUID()).isEmpty(),
					"What the loop recorded holds a part of the hit that did not land, to be fated again: " + harm(ledgers[1], scene.victim.getUUID()));
			sessions[1] = apply(scene, ledgers[1]);
		});
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(asked.size() == 1, "The next loop asked his answer again for the hit: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"The hit came again in the next loop: health " + scene.victim.getHealth());
			helper.assertTrue(sessions[1].ledger().nodes().stream().noneMatch(node -> scene.victim.getUUID().equals(node.subject())
					&& (node.kind().equals(FateKinds.INJURY) || node.kind().equals(FateKinds.DEATH))),
					"The next loop fates a part of the hit again: " + sessions[1].ledger().nodes());
			scene.finish();
		});
	}

	// ---- the recording

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "keys")
	public static void theInjuryAndDeathOfADeclaredAttackAreRecordedWithItsKeyAndNoOtherNodeIs(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Zombie attacker = scene.mob(EntityType.ZOMBIE, 4.5, 2.5);
		LedgerRecording recording = record(scene, "keys");
		helper.runAfterDelay(2, () -> hurt(scene, attacker, 2.0F));
		helper.runAfterDelay(16, () -> blast(scene, attacker, scene.victim));
		helper.runAfterDelay(30, () -> {
			try (FateLedger.AttackScope attack = FateLedger.attackInstance()) {
				hurt(scene, attacker, 2.0F);
				FateLedger.node(scene.level.getServer(), FateKinds.EFFECT_GAINED, scene.victim.getUUID(), glowing(), picture());
			}
		});
		helper.runAfterDelay(34, () -> {
			Ledger recorded = recording.cut();
			List<FateNode> harm = harm(recorded, scene.victim.getUUID());
			helper.assertTrue(harm.size() == 4, "Fixture: an injury of no declared attack, the blast's injury and death, and an injury of a "
					+ "second attack were recorded: " + harm);
			FateNode alone = harm.get(0);
			FateNode explosion = harm.get(1);
			FateNode killing = harm.get(2);
			FateNode later = harm.get(3);
			helper.assertTrue(!alone.payload().contains(FateKinds.HIT), "An injury of no declared attack carries a key: " + alone.payload());
			helper.assertTrue(explosion.kind().equals(FateKinds.INJURY) && killing.kind().equals(FateKinds.DEATH)
					&& explosion.payload().contains(FateKinds.HIT) && killing.payload().contains(FateKinds.HIT)
					&& explosion.payload().getLong(FateKinds.HIT) == killing.payload().getLong(FateKinds.HIT),
					"The two parts of the blast do not carry one key: " + explosion.payload() + " and " + killing.payload());
			helper.assertTrue(later.payload().contains(FateKinds.HIT)
					&& later.payload().getLong(FateKinds.HIT) != explosion.payload().getLong(FateKinds.HIT),
					"The injury of a second attack carries the key of the first, or none: " + later.payload());
			List<FateNode> effects = recorded.nodes().stream().filter(node -> node.kind().equals(FateKinds.EFFECT_GAINED)).toList();
			helper.assertTrue(effects.size() == 1 && !effects.get(0).payload().contains(FateKinds.HIT),
					"A node that is neither an injury nor a death carries the key of the attack it was recorded in: " + effects);
			scene.finish();
		});
	}

	// An attack declared inside another is a hit of its own; what the outer one deals outside it is the outer one's.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "nested")
	public static void anAttackInsideAnotherIsAHitOfItsOwn(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Zombie attacker = scene.mob(EntityType.ZOMBIE, 4.5, 2.5);
		LedgerRecording recording = record(scene, "nested");
		helper.runAfterDelay(2, () -> {
			try (FateLedger.AttackScope outer = FateLedger.attackInstance()) {
				hurt(scene, attacker, 2.0F);
				try (FateLedger.AttackScope inner = FateLedger.attackInstance()) {
					hurt(scene, attacker, 2.0F);
				}
			}
		});
		helper.runAfterDelay(6, () -> {
			List<FateNode> injuries = harm(recording.cut(), scene.victim.getUUID());
			helper.assertTrue(injuries.size() == 2 && injuries.get(0).payload().contains(FateKinds.HIT)
					&& injuries.get(1).payload().contains(FateKinds.HIT)
					&& injuries.get(0).payload().getLong(FateKinds.HIT) != injuries.get(1).payload().getLong(FateKinds.HIT),
					"An attack inside another is not a hit of its own, apart from the one around it: " + injuries);
			scene.finish();
		});
	}

	// What an injury of one hit and an injury of another become when the recording coalesces: a barrage is one injury, but the
	// injury of a declared attack is the part of its hit, and so it is not merged into what another hit left a few ticks before.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "merge")
	public static void anInjuryOfADeclaredAttackIsNotMergedIntoTheInjuryOfAnotherHit(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Zombie attacker = scene.mob(EntityType.ZOMBIE, 4.5, 2.5);
		LedgerRecording recording = record(scene, "merge");
		float[] lost = new float[3];
		helper.runAfterDelay(2, () -> lost[0] = hurt(scene, attacker, 2.0F));
		helper.runAfterDelay(5, () -> {
			try (FateLedger.AttackScope attack = FateLedger.attackInstance()) {
				lost[1] = hurt(scene, attacker, 2.0F);
				lost[2] = hurt(scene, attacker, 2.0F);
			}
		});
		helper.runAfterDelay(8, () -> {
			List<FateNode> injuries = harm(recording.cut(), scene.victim.getUUID());
			helper.assertTrue(lost[0] > 0.0F && lost[1] > 0.0F && lost[2] > 0.0F,
					"Fixture: all three hurts injured him: " + lost[0] + ", " + lost[1] + ", " + lost[2]);
			helper.assertTrue(injuries.size() == 2 && !injuries.get(0).payload().contains(FateKinds.HIT)
					&& injuries.get(1).payload().contains(FateKinds.HIT),
					"The injury of the declared attack was merged into the one of another hit, or not left whole: " + injuries);
			helper.assertTrue(Math.abs(injuries.get(0).payload().getFloat("Lost") - lost[0]) < 1.0E-4F,
					"The injury of the other hit was not left as it was: " + injuries.get(0).payload());
			helper.assertTrue(Math.abs(injuries.get(1).payload().getFloat("Lost") - (lost[1] + lost[2])) < 1.0E-4F,
					"The two hurts of the declared attack were not one injury of it: " + injuries.get(1).payload());
			scene.finish();
		});
	}

	// ---- an avoided death takes its hit with it

	// The control: the death of the hit stands, so the injury comes too, after the death, and both are recorded as what
	// happened, in the order they were recorded, with the key that keeps them one hit in the next loop.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stands")
	public static void theInjuriesOfAHitWhoseFatedDeathStandsAreBroughtAboutShownAndRecordedWithIt(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		SHOWN.clear();
		UUID victim = scene.victim.getUUID();
		LedgerRecording recording = record(scene, "stands");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isDeadOrDying(), "Fixture: the fated death stood");
			helper.assertTrue(!session.running() && session.summary().applied() == 2 && session.summary().voided() == 0,
					"The death that stood and the injury of its hit were not both counted as brought about: " + session.summary());
			List<FateNode> recorded = harm(recording.cut(), victim);
			helper.assertTrue(recorded.size() == 2 && recorded.get(0).kind().equals(FateKinds.INJURY)
					&& recorded.get(1).kind().equals(FateKinds.DEATH),
					"The hit that stood was not recorded again as its injury and then its death: " + recorded);
			helper.assertTrue(recorded.stream().allMatch(node -> node.payload().getLong(FateKinds.HIT) == 1L),
					"The hit that stood lost the key that keeps its parts one hit: " + recorded);
			helper.assertTrue(shownFor(victim) == 2, "The cause of the hit that stood was not shown for both of its parts: " + SHOWN);
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "avoided_whole")
	public static void everyInjuryOfTheHitIsAvoidedWithItsDeathAndOnlyTheirs(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		SHOWN.clear();
		UUID victim = scene.victim.getUUID();
		List<LivingEntity> asked = answer(scene, Integer.MAX_VALUE, scene.victim);
		LedgerRecording recording = record(scene, "avoided_whole");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(14.0F, MAX, 1L), picture())
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.INJURY, victim, ARMED, injury(16.0F, MAX, 0L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(asked.size() == 1, "Fixture: the fated death reached the answer once: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == 16.0F,
					"Only the injury that is no part of the hit should have lowered his health, to 16: " + scene.victim.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 1 && session.summary().voided() == 3,
					"The injuries of the avoided hit and its death were not counted as void, the other injury as brought about: "
							+ session.summary());
			List<FateNode> recorded = harm(recording.cut(), victim);
			helper.assertTrue(recorded.size() == 1 && recorded.get(0).kind().equals(FateKinds.INJURY)
					&& !recorded.get(0).payload().contains(FateKinds.HIT),
					"What was recorded is not the one injury that came: " + recorded);
			helper.assertTrue(shownFor(victim) == 1, "The cause was shown for more than the one injury that came: " + SHOWN);
			scene.finish();
		});
	}

	// The same, with the death written first: the order of the ledger does not decide what a hit is.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "death_first")
	public static void aDeathListedBeforeItsInjuryAvoidsItAsWell(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		answer(scene, Integer.MAX_VALUE, scene.victim);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"An injury listed after the avoided death of its hit lowered his health: " + scene.victim.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 0 && session.summary().voided() == 2,
					"The avoided hit was not counted as void whole: " + session.summary());
			scene.finish();
		});
	}

	// ---- what is not of the hit stays as it was

	// The injury of a key and the death of the same key at another tick are not one hit: not when the subject is there, and not
	// when he is not and both wait for him, to come due at the same tick when he arrives.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "other_tick")
	public static void anInjuryAtAnotherTickThanTheAvoidedDeathOfItsKeyStillLands(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		Pig pig = arriving(scene);
		List<LivingEntity> asked = answer(scene, Integer.MAX_VALUE, scene.victim, pig);
		LedgerRecording recording = record(scene, "other_tick");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED + 4, death(1L), picture())
				.node(FateKinds.INJURY, pig.getUUID(), ARMED, injury(4.0F, 10.0F, 1L), picture())
				.node(FateKinds.DEATH, pig.getUUID(), ARMED + 4, death(1L), picture())
				.length(40)
				.build());
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(asked.size() == 1, "Fixture: the fated death reached the answer once: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == 8.0F,
					"An injury that came before the death of its key did not land: " + scene.victim.getHealth());
			helper.assertTrue(session.running() && session.summary().applied() == 1 && session.summary().voided() == 1
					&& session.summary().waiting() == 2,
					"Fixture: the two nodes of the pig wait for him, the player's injury came and his death was void: " + session.summary());
			List<FateNode> recorded = harm(recording.cut(), victim);
			helper.assertTrue(recorded.size() == 1 && recorded.get(0).kind().equals(FateKinds.INJURY),
					"The injury at another tick was not recorded again: " + recorded);
			helper.assertTrue(scene.level.addFreshEntity(pig), "Fixture: the subject arrives");
		});
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(asked.size() == 2 && asked.get(1) == pig, "Fixture: the fated death of the pig reached the answer: " + asked);
			helper.assertTrue(pig.isAlive() && pig.getHealth() == 4.0F,
					"The injury of a key, which waited with the death of the same key at another tick, was avoided with it: " + pig.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 2 && session.summary().voided() == 2,
					"The injuries were not both counted as brought about and the deaths as void: " + session.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "other_attack")
	public static void anInjuryOfAnotherAttackAtTheSameTickStillLands(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		answer(scene, Integer.MAX_VALUE, scene.victim);
		LedgerRecording recording = record(scene, "other_attack");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 2L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == 8.0F,
					"An injury of another attack did not land when the death of the first was avoided: " + scene.victim.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 1 && session.summary().voided() == 1,
					"The injury of the other attack was not counted as brought about: " + session.summary());
			helper.assertTrue(harm(recording.cut(), victim).size() == 1, "The injury of the other attack was not recorded again");
			scene.finish();
		});
	}

	// What no add-on declared as one attack is not guessed to be one: the injury of a death an answer avoided, with no key on
	// either, still lands, and so does an injury that comes alone.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "undeclared")
	public static void anInjuryOfNoDeclaredAttackStillLandsWhateverComesWithIt(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		UUID victim = scene.victim.getUUID();
		answer(scene, Integer.MAX_VALUE, scene.victim);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 0L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(0L), picture())
				.node(FateKinds.INJURY, pig.getUUID(), ARMED, injury(4.0F, 10.0F, 0L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == 8.0F,
					"An injury with no key did not land when the death at its tick was avoided: " + scene.victim.getHealth());
			helper.assertTrue(pig.getHealth() == 4.0F, "An injury that came alone did not land: " + pig.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 2 && session.summary().voided() == 1,
					"The injuries were not counted as brought about and the death as void: " + session.summary());
			scene.finish();
		});
	}

	// The key is one attack's, and an attack may reach several subjects: what is avoided is the hit of the subject whose death
	// was, not the injury of another who has the same key and no death.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "other_subject")
	public static void theInjuryOfAnotherSubjectWithTheSameKeyStillLands(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		UUID victim = scene.victim.getUUID();
		answer(scene, Integer.MAX_VALUE, scene.victim);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.INJURY, pig.getUUID(), ARMED, injury(4.0F, 10.0F, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"The injury of the subject whose death was avoided was brought about: " + scene.victim.getHealth());
			helper.assertTrue(pig.getHealth() == 4.0F,
					"The injury of another subject, of the same attack, was avoided with the first one's death: " + pig.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 1 && session.summary().voided() == 2,
					"The pig's injury was not counted as brought about, and the player's two nodes as void: " + session.summary());
			scene.finish();
		});
	}

	// A death that is carried by an attacker waits for his attack and is settled by it: it is no arbiter of a hit, and the
	// injury of its key comes at its tick as any other.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "lasting")
	public static void aLastingDeathDoesNotDecideTheInjuryOfItsKey(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Zombie attacker = scene.mob(EntityType.ZOMBIE, 4.5, 2.5);
		UUID victim = scene.victim.getUUID();
		CompoundTag carried = death(1L);
		carried.putUUID(FateKinds.CARRIED_BY, attacker.getUUID());
		carried.putInt(FateKinds.WINDOW, 5);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, carried, picture())
				.build());
		helper.runAfterDelay(15, () -> helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == 8.0F,
				"The injury of the key of a carried death did not land at its tick: " + scene.victim.getHealth()));
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(!session.running() && session.summary().applied() == 1 && session.summary().voided() == 1,
					"The injury was not counted as brought about, nor the carried death, which no attack settled, as void: " + session.summary());
			scene.finish();
		});
	}

	// ---- when the hit cannot come due at once

	// His nodes wait for him while the span lasts; the parts of a hit wait together and come due together, so that what an answer
	// does to the death is done to the injury as well. An earlier node of his that waits keeps the hit behind it, and the hit's
	// parts stay together there too.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "waiting")
	public static void aHitWhoseSubjectIsNotThereYetComesDueWhole(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Pig pig = arriving(scene);
		UUID id = pig.getUUID();
		answer(scene, Integer.MAX_VALUE, pig);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, id, ARMED - 2, injury(7.0F, 10.0F, 0L), picture())
				.node(FateKinds.INJURY, id, ARMED, injury(5.0F, 10.0F, 1L), picture())
				.node(FateKinds.DEATH, id, ARMED, death(1L), picture())
				.length(40)
				.build());
		helper.runAfterDelay(16, () -> helper.assertTrue(session.running() && session.summary().waiting() == 3 && session.summary().applied() == 0,
				"Fixture: the earlier node and both parts of the hit wait for the subject who is not there: " + session.summary()));
		helper.runAfterDelay(20, () -> helper.assertTrue(scene.level.addFreshEntity(pig), "Fixture: the subject arrives"));
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(pig.isAlive() && pig.getHealth() == 7.0F,
					"The injury of a hit that waited for its subject was brought about when the death was avoided: " + pig.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 1 && session.summary().voided() == 2,
					"The hit that waited was not counted as void whole: " + session.summary());
			scene.finish();
		});
	}

	// A subject who does not come in the span: his hit is void whole when the span ends.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "never")
	public static void aHitWhoseSubjectNeverComesIsVoidWholeWhenTheSpanEnds(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID id = arriving(scene).getUUID();
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, id, ARMED, injury(5.0F, 10.0F, 1L), picture())
				.node(FateKinds.DEATH, id, ARMED, death(1L), picture())
				.length(20)
				.build());
		helper.runAfterDelay(16, () -> helper.assertTrue(session.running() && session.summary().waiting() == 2,
				"Fixture: both parts of the hit wait for the subject who is not there: " + session.summary()));
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(!session.running() && session.summary().applied() == 0 && session.summary().voided() == 2
					&& session.summary().waiting() == 0,
					"The hit of a subject who did not come was not counted as void whole when the span ended: " + session.summary());
			scene.finish();
		});
	}

	// Nothing of a hit comes to a subject who is out of the fate, and every part of it is counted as void.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "exempt")
	public static void aHitOfASubjectWhoIsOutOfTheFateIsVoidWhole(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		LedgerRecording recording = record(scene, "exempt");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(4, () -> session.exempt(victim, JojoMod.resLoc("gametest_hit_erase")));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"A hit came to a subject who was out of the fate: " + scene.victim.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 0 && session.summary().voided() == 2,
					"Both parts of the hit were not counted as void: " + session.summary());
			helper.assertTrue(harm(recording.cut(), victim).isEmpty(), "A part of the hit was recorded");
			scene.finish();
		});
	}

	// A player who stepped out of the game takes nothing from fate, and nothing of the hit is left to count.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "creative")
	public static void aHitOfAPlayerWhoIsInCreativeModeIsVoidWhole(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		List<LivingEntity> asked = answer(scene, Integer.MAX_VALUE, scene.victim);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(4, () -> scene.victim.setGameMode(GameType.CREATIVE));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(asked.isEmpty() && scene.victim.getHealth() == MAX,
					"A hit came to a player in creative mode: " + scene.victim.getHealth() + " " + asked);
			helper.assertTrue(!session.running() && session.summary().applied() == 0 && session.summary().voided() == 2,
					"Both parts of the hit were not counted as void for a player in creative mode: " + session.summary());
			scene.finish();
		});
	}

	// A subject whose health has run out by the time the hit comes, with no death that fate heard of, has no hit to take.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "dying")
	public static void aHitOfASubjectWhoIsDyingAlreadyIsVoidWhole(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		UUID id = pig.getUUID();
		List<LivingEntity> asked = answer(scene, Integer.MAX_VALUE, pig);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, id, ARMED, injury(5.0F, 10.0F, 1L), picture())
				.node(FateKinds.DEATH, id, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(4, () -> pig.setHealth(0.0F));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(asked.isEmpty(), "A death was fated on a subject who was dying already: " + asked);
			helper.assertTrue(!session.running() && session.summary().applied() == 0 && session.summary().voided() == 2,
					"Both parts of the hit of a subject who was dying already were not counted as void: " + session.summary());
			scene.finish();
		});
	}

	// ---- fixtures

	private static FateCause picture() {
		return FateCause.ofAbility(PICTURE);
	}

	private static Ledger.Builder ledger() {
		return Ledger.builder(JojoMod.resLoc("gametest_hit_ledger"));
	}

	// a pig that is not in the level: whoever names it in a ledger waits for him, until the test adds it
	private static Pig arriving(FateAttackEvadedGameTests.Scene scene) {
		Pig pig = EntityType.PIG.create(scene.level);
		Vec3 at = scene.spot(2.5, 2.5);
		pig.moveTo(at.x, at.y, at.z, 90.0F, 0.0F);
		pig.setNoAi(true);
		pig.setNoGravity(true);
		pig.setPersistenceRequired();
		scene.afterwards(pig);
		return pig;
	}

	private static CompoundTag glowing() {
		CompoundTag effect = new CompoundTag();
		effect.putString("Effect", "minecraft:glowing");
		effect.putInt("Amplifier", 0);
		effect.putInt("Duration", 400);
		effect.putBoolean("Visible", true);
		effect.putBoolean("ShowIcon", true);
		return effect;
	}

	private static CompoundTag injury(float healthAfter, float max, long hit) {
		CompoundTag payload = new CompoundTag();
		payload.putFloat("HealthAfter", healthAfter);
		payload.putFloat("MaxHealth", max);
		payload.putFloat("Lost", max - healthAfter);
		return withKey(payload, hit);
	}

	private static CompoundTag death(long hit) {
		return withKey(new CompoundTag(), hit);
	}

	private static CompoundTag withKey(CompoundTag payload, long hit) {
		if (hit != 0L) {
			payload.putLong(FateKinds.HIT, hit);
		}
		return payload;
	}

	// no natural regeneration: what he has is what the fate left
	private static void calm(FateAttackEvadedGameTests.Scene scene) {
		scene.victim.getFoodData().setFoodLevel(10);
		scene.victim.getFoodData().setSaturation(0.0F);
	}

	private static long shownFor(UUID subject) {
		return SHOWN.stream().filter(subject::equals).count();
	}

	// his injuries and deaths in the order of the ledger
	private static List<FateNode> harm(Ledger ledger, UUID subject) {
		return ledger.nodes().stream().filter(node -> subject.equals(node.subject())
				&& (node.kind().equals(FateKinds.INJURY) || node.kind().equals(FateKinds.DEATH))).toList();
	}

	private static LedgerRecording record(FateAttackEvadedGameTests.Scene scene, String name) {
		LedgerRecording recording = FateLedger.record(scene.level.getServer(),
				new LedgerRequest(JojoMod.resLoc("gametest_fate_" + name), null, null)).orElseThrow();
		scene.base.afterTest(recording::close);
		return recording;
	}

	private static LedgerSession apply(FateAttackEvadedGameTests.Scene scene, Ledger ledger) {
		LedgerSession fate = FateLedger.apply(scene.level.getServer(), ledger, ApplyRequest.plain()).orElseThrow();
		scene.base.afterTest(() -> fate.end(OVER));
		return fate;
	}

	/** A plain hurt of the attacker's on the player; what it took from his health. */
	private static float hurt(FateAttackEvadedGameTests.Scene scene, LivingEntity attacker, float amount) {
		float before = scene.victim.getHealth();
		scene.victim.invulnerableTime = 0;
		scene.victim.hurt(scene.level.damageSources().mobAttack(attacker), amount);
		return before - scene.victim.getHealth();
	}

	/**
	 * Bites the Dust's blast on its target, as the add-on deals it: the explosion part is dealt and injures; the killing part is
	 * held, and its death is written into the ledger by hand (the hooks never see a death that was held); both inside one attack
	 * the add-on declared.
	 */
	private static void blast(FateAttackEvadedGameTests.Scene scene, LivingEntity attacker, LivingEntity target) {
		try (FateLedger.AttackScope attack = FateLedger.attackInstance()) {
			DamageSource source = scene.level.damageSources().mobAttack(attacker);
			target.invulnerableTime = 0;
			target.hurt(source, 8.0F);
			FateLedger.node(scene.level.getServer(), FateKinds.DEATH, target.getUUID(), new CompoundTag(), FateCause.of(source, PICTURE));
		}
	}

	/**
	 * The answer of whatever meets the fated death of these subjects, the passive of King Crimson in its way: the hit is cancelled
	 * and declared avoided, as long as it has {@code uses} left; the subject is asked about each fated death that reaches him.
	 */
	private static List<LivingEntity> answer(FateAttackEvadedGameTests.Scene scene, int uses, LivingEntity... subjects) {
		List<LivingEntity> asked = new ArrayList<>();
		List<LivingEntity> answered = List.of(subjects);
		SHOWN.clear();
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (event.getSource() instanceof FateDamageSource fate && answered.contains(event.getEntity())) {
				asked.add(event.getEntity());
				if (asked.size() <= uses) {
					fate.avoid();
					event.setCanceled(true);
				}
			}
		});
		return asked;
	}

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}
}
