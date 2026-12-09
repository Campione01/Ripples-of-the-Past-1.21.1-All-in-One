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
import rotp.core.subsystems.fate.FateRuntime;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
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
 * blast: an explosion that injures, then a killing part) is recorded as a death and the injuries and effects that came with it,
 * which are one hit, marked with {@link FateKinds#HIT}. When that death comes due and an answer avoids it
 * ({@link FateDamageSource#avoid()}), the hit did not land: its injuries and effects are void with it, so nothing of the hit is
 * left on the subject, shown, or recorded for the next loop to fate again. An injury or an effect that is not of the hit (one
 * that comes alone, at another tick, of another attack or of none that was declared) is brought about as before.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateSameHitGameTests {
	private static final String BATCH = "jojo_ripples_fate_hit_";
	private static final int ARMED = 10;
	private static final float MAX = 20.0F;
	private static final ResourceLocation PICTURE = JojoMod.resLoc("gametest_hit_picture");
	private static final ResourceLocation OVER = JojoMod.resLoc("gametest_hit_over");
	private static final ResourceLocation BROKEN = JojoMod.resLoc("gametest_hit_broken");
	/** Who the test's cause visual was shown for, in order. */
	private static final List<UUID> SHOWN = new ArrayList<>();

	static {
		FateLedger.registerCauseVisual(PICTURE, (subject, node) -> SHOWN.add(subject.getUUID()));
		FateLedger.registerCauseVisual(BROKEN, (subject, node) -> {
			throw new IllegalStateException("A cause visual that fails, for a part of a hit that cannot be brought about");
		});
	}

	private FateSameHitGameTests() {}

	// ---- the hit as it is recorded and then fated again

	// The whole path of the defect: a blast of two parts is recorded as it is dealt, the loop is rewound, the ledger comes due on
	// the same player, whose answer avoids the killing part, and the loop that comes after it is made of what this one recorded.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "recorded")
	public static void anInjuryOfTheAttackOfAnAvoidedFatedDeathIsAvoidedWithItAndTheNextLoopFatesNeither(GameTestHelper helper) {
		wholePath(helper, false);
	}

	// The same, with an effect that the blast left on him (a totem's, say): it is a part of the hit too.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "recorded_effect")
	public static void anEffectOfTheAttackOfAnAvoidedFatedDeathIsAvoidedWithItAndTheNextLoopFatesNeither(GameTestHelper helper) {
		wholePath(helper, true);
	}

	// ---- the recording

	// What a declared attack records of one subject, its death, its injuries and the effects it puts on him or takes from him, carries
	// its key; nothing else does, nor does what no declared attack recorded.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "keys")
	public static void thePartsOfADeclaredAttackAreRecordedWithItsKeyAndNoOtherNodeIs(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		Zombie attacker = scene.mob(EntityType.ZOMBIE, 4.5, 2.5);
		LedgerRecording recording = record(scene, "keys");
		helper.runAfterDelay(2, () -> hurt(scene, attacker, 2.0F));
		helper.runAfterDelay(8, () -> scene.victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600)));
		helper.runAfterDelay(16, () -> blast(scene, attacker, scene.victim, false));
		helper.runAfterDelay(30, () -> {
			try (FateLedger.AttackScope attack = FateLedger.attackInstance()) {
				hurt(scene, attacker, 2.0F);
				scene.victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, 400));
				scene.victim.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
				FateLedger.node(scene.level.getServer(), FateKinds.HELP, victim, help(), picture());
			}
		});
		helper.runAfterDelay(34, () -> {
			Ledger recorded = recording.cut();
			List<FateNode> harm = harm(recorded, victim);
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
			List<FateNode> effects = effects(recorded, victim);
			helper.assertTrue(effects.size() == 3 && effects.get(0).kind().equals(FateKinds.EFFECT_GAINED)
					&& effects.get(1).kind().equals(FateKinds.EFFECT_GAINED) && effects.get(2).kind().equals(FateKinds.EFFECT_LOST),
					"Fixture: an effect put on him outside any declared attack, and one put on him and one taken from him in the second: " + effects);
			helper.assertTrue(!effects.get(0).payload().contains(FateKinds.HIT),
					"An effect of no declared attack carries a key: " + effects.get(0).payload());
			helper.assertTrue(effects.get(1).payload().contains(FateKinds.HIT) && effects.get(2).payload().contains(FateKinds.HIT)
					&& effects.get(1).payload().getLong(FateKinds.HIT) == later.payload().getLong(FateKinds.HIT)
					&& effects.get(2).payload().getLong(FateKinds.HIT) == later.payload().getLong(FateKinds.HIT),
					"The effect that a declared attack put on him and the one it took from him do not carry its key: " + effects);
			List<FateNode> help = recorded.nodes().stream().filter(node -> node.kind().equals(FateKinds.HELP)).toList();
			helper.assertTrue(help.size() == 1 && !help.get(0).payload().contains(FateKinds.HIT),
					"A node that is no part of a hit carries the key of the attack it was recorded in: " + help);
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

	// The same for an effect: one that a hit puts on him is not merged into the same effect of another hit, which the recording would
	// do with two of them a few ticks apart; the two puttings on of one declared attack are one effect of it, the later strength standing.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "merge_effect")
	public static void anEffectOfADeclaredAttackIsNotMergedIntoTheEffectOfAnotherHit(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		LedgerRecording recording = record(scene, "merge_effect");
		helper.runAfterDelay(2, () -> scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 0)));
		helper.runAfterDelay(5, () -> {
			try (FateLedger.AttackScope attack = FateLedger.attackInstance()) {
				scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1));
				scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 2));
			}
		});
		helper.runAfterDelay(8, () -> {
			try (FateLedger.AttackScope attack = FateLedger.attackInstance()) {
				scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 3));
			}
		});
		helper.runAfterDelay(12, () -> {
			List<FateNode> effects = effects(recording.cut(), scene.victim.getUUID());
			helper.assertTrue(effects.size() == 3 && !effects.get(0).payload().contains(FateKinds.HIT)
					&& effects.get(1).payload().contains(FateKinds.HIT) && effects.get(2).payload().contains(FateKinds.HIT)
					&& effects.get(1).payload().getLong(FateKinds.HIT) != effects.get(2).payload().getLong(FateKinds.HIT),
					"The effect of a declared attack was merged into the one of another hit, or not left whole: " + effects);
			helper.assertTrue(effects.get(0).payload().getInt("Amplifier") == 0 && effects.get(1).payload().getInt("Amplifier") == 2
					&& effects.get(2).payload().getInt("Amplifier") == 3,
					"The effects were not left as they were, the later strength of one attack standing: " + effects);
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

	// A hit has one verdict, its first death's: a second death with the key is a part of the hit, not another hit that an answer is
	// asked about again; an answer that has nothing left for it would let the hit land after all.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "two_deaths")
	public static void aSecondDeathOfTheHitIsAvoidedWithTheFirstAndIsNotAskedAbout(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		List<LivingEntity> asked = answer(scene, 1, scene.victim);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, victim, ARMED, injury(8.0F, MAX, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(asked.size() == 1, "The second death of the avoided hit was asked about on its own: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"The second death of the avoided hit, or its injury, landed: " + scene.victim.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 0 && session.summary().voided() == 3,
					"The three nodes of the avoided hit were not counted as void: " + session.summary());
			scene.finish();
		});
	}

	// The control for the effects: the death of the hit stands, so its effects come too, after it, and are recorded as what happened in
	// the order the hit was recorded, the death where it was, with the key that keeps them one hit in the next loop.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stands_effect")
	public static void theEffectsOfAHitWhoseFatedDeathStandsAreBroughtAboutAndRecordedWithItInTheOrderTheyWere(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		SHOWN.clear();
		UUID victim = scene.victim.getUUID();
		scene.victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600));
		LedgerRecording recording = record(scene, "stands_effect");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.EFFECT_GAINED, victim, ARMED, effect(MobEffects.GLOWING, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.node(FateKinds.EFFECT_GAINED, victim, ARMED, effect(MobEffects.WEAKNESS, 1L), picture())
				.node(FateKinds.EFFECT_LOST, victim, ARMED, lost(MobEffects.MOVEMENT_SLOWDOWN, 1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isDeadOrDying(), "Fixture: the fated death stood");
			helper.assertTrue(!session.running() && session.summary().applied() == 4 && session.summary().voided() == 0,
					"The death that stood and the effects of its hit were not all counted as brought about: " + session.summary());
			List<FateNode> recorded = hitNodes(recording.cut(), victim);
			helper.assertTrue(recorded.size() == 4 && recorded.get(0).kind().equals(FateKinds.EFFECT_GAINED)
					&& recorded.get(0).payload().getString("Effect").equals(id(MobEffects.GLOWING))
					&& recorded.get(1).kind().equals(FateKinds.DEATH) && recorded.get(2).kind().equals(FateKinds.EFFECT_GAINED)
					&& recorded.get(2).payload().getString("Effect").equals(id(MobEffects.WEAKNESS))
					&& recorded.get(3).kind().equals(FateKinds.EFFECT_LOST)
					&& recorded.get(3).payload().getString("Effect").equals(id(MobEffects.MOVEMENT_SLOWDOWN)),
					"The hit that stood was not recorded again in the order it was recorded, the death where it was: " + recorded);
			helper.assertTrue(recorded.stream().allMatch(node -> node.payload().getLong(FateKinds.HIT) == 1L),
					"The hit that stood lost the key that keeps its parts one hit: " + recorded);
			helper.assertTrue(shownFor(victim) == 4, "The cause of the hit that stood was not shown for all of its parts: " + SHOWN);
			scene.finish();
		});
	}

	// A part of a hit that cannot be brought about is void, and the death and the rest of the hit still come and are recorded as they
	// were: one node's failure is no other's, and a death that stood and was not recorded would be fated again by the next loop.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "failing_part")
	public static void aPartOfTheHitThatCannotBeBroughtAboutIsVoidAndTheRestOfTheHitStillComes(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		SHOWN.clear();
		UUID victim = scene.victim.getUUID();
		LedgerRecording recording = record(scene, "failing_part");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.EFFECT_GAINED, victim, ARMED, effect(MobEffects.WEAKNESS, 1L), FateCause.ofAbility(BROKEN))
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.node(FateKinds.EFFECT_GAINED, victim, ARMED, effect(MobEffects.GLOWING, 1L), picture())
				.build());
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isDeadOrDying(), "Fixture: the fated death stood");
			helper.assertTrue(!session.running() && session.summary().applied() == 2 && session.summary().voided() == 1,
					"The part that could not be brought about was not the only one counted as void: " + session.summary());
			List<FateNode> recorded = hitNodes(recording.cut(), victim);
			helper.assertTrue(recorded.size() == 2 && recorded.get(0).kind().equals(FateKinds.DEATH)
					&& recorded.get(1).kind().equals(FateKinds.EFFECT_GAINED)
					&& recorded.get(1).payload().getString("Effect").equals(id(MobEffects.GLOWING)),
					"The death and the part that came were not recorded as they were: " + recorded);
			helper.assertTrue(shownFor(victim) == 2, "The cause was not shown for the death and the part that came: " + SHOWN);
			scene.finish();
		});
	}

	// An effect of the hit goes with its death: the one that was to be put on him is not, the one that was to be taken from him stays,
	// and neither is shown or recorded; nor is its injury, whichever kind comes first. What is no part of the hit comes as it was: an
	// effect of another attack, of none that was declared, at another tick, of another subject, and an effect lost as well.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "avoided_effect")
	public static void everyEffectOfTheHitIsAvoidedWithItsDeathAndOnlyTheirs(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		SHOWN.clear();
		UUID victim = scene.victim.getUUID();
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		scene.victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600));
		scene.victim.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 600));
		List<LivingEntity> asked = answer(scene, Integer.MAX_VALUE, scene.victim);
		LedgerRecording recording = record(scene, "avoided_effect");
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.EFFECT_GAINED, victim, ARMED, effect(MobEffects.GLOWING, 1L), picture())
				.node(FateKinds.EFFECT_LOST, victim, ARMED, lost(MobEffects.MOVEMENT_SLOWDOWN, 1L), picture())
				.node(FateKinds.INJURY, victim, ARMED, injury(14.0F, MAX, 1L), picture())
				.node(FateKinds.EFFECT_GAINED, victim, ARMED, effect(MobEffects.WEAKNESS, 2L), picture())
				.node(FateKinds.EFFECT_LOST, victim, ARMED, lost(MobEffects.FIRE_RESISTANCE, 2L), picture())
				.node(FateKinds.EFFECT_GAINED, victim, ARMED, effect(MobEffects.DIG_SPEED, 0L), picture())
				.node(FateKinds.EFFECT_GAINED, pig.getUUID(), ARMED, effect(MobEffects.WATER_BREATHING, 1L), picture())
				.node(FateKinds.DEATH, victim, ARMED, death(1L), picture())
				.node(FateKinds.EFFECT_GAINED, victim, ARMED + 4, effect(MobEffects.NIGHT_VISION, 1L), picture())
				.length(40)
				.build());
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(asked.size() == 1, "Fixture: the fated death reached the answer once: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"The injury of the hit whose fated death an answer avoided was brought about: " + scene.victim.getHealth());
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.GLOWING),
					"The effect of the hit whose fated death an answer avoided was put on him: " + scene.victim.getActiveEffects());
			helper.assertTrue(scene.victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
					"The effect that the hit whose fated death an answer avoided was to take from him was taken: " + scene.victim.getActiveEffects());
			helper.assertTrue(scene.victim.hasEffect(MobEffects.WEAKNESS),
					"An effect of another attack did not come when the death of the first was avoided: " + scene.victim.getActiveEffects());
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.FIRE_RESISTANCE),
					"An effect of another attack that was to be taken from him was not: " + scene.victim.getActiveEffects());
			helper.assertTrue(scene.victim.hasEffect(MobEffects.DIG_SPEED),
					"An effect with no key did not come when the death at its tick was avoided: " + scene.victim.getActiveEffects());
			helper.assertTrue(scene.victim.hasEffect(MobEffects.NIGHT_VISION),
					"An effect of the key of an avoided death, at another tick, was avoided with it: " + scene.victim.getActiveEffects());
			helper.assertTrue(pig.hasEffect(MobEffects.WATER_BREATHING),
					"The effect of another subject, of the same attack, was avoided with the first one's death: " + pig.getActiveEffects());
			helper.assertTrue(!session.running() && session.summary().applied() == 5 && session.summary().voided() == 4,
					"The nodes of the avoided hit were not counted as void, the others as brought about: " + session.summary());
			List<FateNode> recorded = hitNodes(recording.cut(), victim);
			List<String> recordedEffects = recorded.stream().map(node -> node.payload().getString("Effect")).toList();
			helper.assertTrue(recorded.size() == 4 && recordedEffects.containsAll(List.of(id(MobEffects.WEAKNESS),
					id(MobEffects.FIRE_RESISTANCE), id(MobEffects.DIG_SPEED), id(MobEffects.NIGHT_VISION))),
					"What was recorded is not the four effects of the victim that came: " + recorded);
			helper.assertTrue(shownFor(victim) == 4, "The cause was shown for more than the four effects of the victim that came: " + SHOWN);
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

	// ---- when the hit cannot come due at once, or cannot be brought about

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

	// The parts of a hit wait for a subject whom a time stop holds as they wait for one who is not there: together, in the order they were
	// recorded, and they come due together at his release. What an answer does to the death is then done to the injury as well; a hit
	// that waited only by its death would lose its parts, which are brought about with the death or not at all.
	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.HELD_TIME_STOP_FATE_HIT)
	public static void aHitOfASubjectWhomATimeStopHoldsWaitsWholeAndComesDueWholeAtHisRelease(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		UUID id = pig.getUUID();
		List<LivingEntity> asked = answer(scene, Integer.MAX_VALUE, pig);
		GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, new ChunkPos(pig.blockPosition()), 2, 200);
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, id, ARMED, injury(5.0F, 10.0F, 1L), picture())
				.node(FateKinds.DEATH, id, ARMED, death(1L), picture())
				.length(30)
				.build());
		helper.runAfterDelay(ARMED + 6, () -> {
			helper.assertTrue(TimeStopState.shouldFreezeOnServer(pig), "Fixture: the stop holds the pig");
			helper.assertTrue(session.running() && session.summary().waiting() == 2 && session.summary().applied() == 0
							&& session.summary().voided() == 0 && asked.isEmpty() && pig.getHealth() == 10.0F,
					"The parts of a hit whose subject a time stop holds did not all wait for his release: " + session.summary() + " " + asked);
			stop.release();
		});
		helper.runAfterDelay(ARMED + 10, () -> {
			helper.assertTrue(asked.size() == 1 && pig.isAlive() && pig.getHealth() == 10.0F,
					"The hit that waited for the release did not come due once, to be avoided with its death: " + asked.size() + " "
							+ pig.getHealth());
			helper.assertTrue(!session.running() && session.summary().applied() == 0 && session.summary().voided() == 2
							&& session.summary().waiting() == 0,
					"The hit that waited for the release was not counted as void whole: " + session.summary());
			scene.finish();
		});
	}

	// A death that cannot be brought about, because the answer it meets fails, voids the whole of its hit, and the fate goes on with its
	// other nodes: nothing of it comes out of the tick that brings it, which a server could not survive. The test ticks the ledger itself,
	// the one time its nodes are due, so that a failure that came out would be seen here and not as the end of the server.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "failing_death")
	public static void aHitWhoseDeathCannotBeBroughtAboutIsVoidWholeAndTheFateGoesOn(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		UUID id = pig.getUUID();
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (event.getSource() instanceof FateDamageSource && event.getEntity() == pig) {
				throw new IllegalStateException("The answer of the game test fails");
			}
		});
		LedgerSession session = apply(scene, ledger()
				.node(FateKinds.INJURY, id, 0, injury(5.0F, 10.0F, 1L), picture())
				.node(FateKinds.DEATH, id, 0, death(1L), picture())
				.node(FateKinds.INJURY, scene.victim.getUUID(), 0, injury(8.0F, MAX, 0L), picture())
				.build());
		FateRuntime runtime = FateRuntime.current();
		helper.assertTrue(runtime != null, "Fixture: no fate runtime is running");
		try {
			runtime.tickEnd();
		}
		catch (RuntimeException error) {
			helper.fail("The hit whose death could not be brought about let its failure out of the tick: " + error);
		}
		helper.assertTrue(pig.isAlive() && pig.getHealth() == 10.0F,
				"A part of the hit came, or the death did, though the death could not be brought about: " + pig.getHealth());
		helper.assertTrue(scene.victim.getHealth() == 8.0F,
				"The fate did not go on with the node of another subject after the failing hit: " + scene.victim.getHealth());
		helper.assertTrue(!session.running() && session.summary().applied() == 1 && session.summary().voided() == 2,
				"The hit whose death could not be brought about was not counted as void whole, the other node as brought about: "
						+ session.summary());
		scene.finish();
	}

	private static void wholePath(GameTestHelper helper, boolean effect) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		calm(scene);
		UUID victim = scene.victim.getUUID();
		int parts = effect ? 3 : 2;
		// a husk: a zombie burns in the sun, and the injury of its burning is a node of the recording, which follows every creature,
		// and so one more node for the session to count
		Zombie attacker = scene.mob(EntityType.HUSK, 4.5, 2.5);
		List<LivingEntity> asked = answer(scene, 1, scene.victim);
		LedgerRecording first = record(scene, effect ? "effect_first" : "recorded_first");
		LedgerRecording[] second = new LedgerRecording[1];
		LedgerSession[] sessions = new LedgerSession[2];
		Ledger[] ledgers = new Ledger[2];
		helper.runAfterDelay(ARMED, () -> {
			blast(scene, attacker, scene.victim, effect);
			float injured = scene.victim.getHealth();
			helper.assertTrue(injured < MAX && injured > 1.0F, "Fixture: the explosion part of the blast injured him: " + injured);
			helper.assertTrue(!effect || scene.victim.hasEffect(MobEffects.GLOWING), "Fixture: the blast left an effect on him");
			// the rewind: he is whole again, and what befell him is the ledger; the loop after it records what it brings about
			scene.victim.setHealth(MAX);
			ledgers[0] = first.cut();
			first.close();
			scene.victim.removeAllEffects();
			helper.assertTrue(hitNodes(ledgers[0], victim).size() == parts,
					"Fixture: the blast was recorded as its injury, its death" + (effect ? " and its effect" : "") + ": " + ledgers[0].nodes());
			second[0] = record(scene, effect ? "effect_second" : "recorded_second");
			SHOWN.clear();
			sessions[0] = apply(scene, ledgers[0]);
		});
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(asked.size() == 1, "Fixture: the fated death reached the answer once: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX,
					"The injury of the hit whose fated death an answer avoided was brought about: health " + scene.victim.getHealth());
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.GLOWING),
					"The effect of the hit whose fated death an answer avoided was put on him: " + scene.victim.getActiveEffects());
			helper.assertTrue(!sessions[0].running() && sessions[0].summary().applied() == 0 && sessions[0].summary().voided() == parts,
					(effect ? "The injury, the effect and the death of the avoided hit were not all counted as void: "
							: "The injury and the death of the avoided hit were not both counted as void: ") + sessions[0].summary());
			helper.assertTrue(shownFor(victim) == 0, "The cause of an avoided hit was shown: " + SHOWN);
			ledgers[1] = second[0].cut();
			helper.assertTrue(hitNodes(ledgers[1], victim).isEmpty(),
					"What the loop recorded holds a part of the hit that did not land, to be fated again: " + hitNodes(ledgers[1], victim));
			sessions[1] = apply(scene, ledgers[1]);
		});
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(asked.size() == 1, "The next loop asked his answer again for the hit: " + asked);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == MAX && !scene.victim.hasEffect(MobEffects.GLOWING),
					"The hit came again in the next loop: health " + scene.victim.getHealth() + ", " + scene.victim.getActiveEffects());
			helper.assertTrue(hitNodes(sessions[1].ledger(), victim).isEmpty(),
					"The next loop fates a part of the hit again: " + sessions[1].ledger().nodes());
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

	private static String id(Holder<MobEffect> which) {
		return which.unwrapKey().orElseThrow().location().toString();
	}

	private static CompoundTag effect(Holder<MobEffect> which, long hit) {
		CompoundTag effect = new CompoundTag();
		effect.putString("Effect", id(which));
		effect.putInt("Amplifier", 0);
		effect.putInt("Duration", 400);
		effect.putBoolean("Visible", true);
		effect.putBoolean("ShowIcon", true);
		return withKey(effect, hit);
	}

	private static CompoundTag lost(Holder<MobEffect> which, long hit) {
		CompoundTag effect = new CompoundTag();
		effect.putString("Effect", id(which));
		return withKey(effect, hit);
	}

	private static CompoundTag help() {
		CompoundTag payload = new CompoundTag();
		payload.putFloat("HealthAfter", MAX);
		payload.putFloat("MaxHealth", MAX);
		return payload;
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

	// his deaths, injuries and effects in the order of the ledger
	private static List<FateNode> hitNodes(Ledger ledger, UUID subject) {
		return ledger.nodes().stream().filter(node -> subject.equals(node.subject())
				&& (node.kind().equals(FateKinds.INJURY) || node.kind().equals(FateKinds.DEATH) || isEffect(node))).toList();
	}

	// the effects he gained and lost in the order of the ledger
	private static List<FateNode> effects(Ledger ledger, UUID subject) {
		return ledger.nodes().stream().filter(node -> subject.equals(node.subject()) && isEffect(node)).toList();
	}

	private static boolean isEffect(FateNode node) {
		return node.kind().equals(FateKinds.EFFECT_GAINED) || node.kind().equals(FateKinds.EFFECT_LOST);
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
	 * the add-on declared. With {@code effect}, the blast also leaves an effect on its target, as a totem it uses up would.
	 */
	private static void blast(FateAttackEvadedGameTests.Scene scene, LivingEntity attacker, LivingEntity target, boolean effect) {
		try (FateLedger.AttackScope attack = FateLedger.attackInstance()) {
			DamageSource source = scene.level.damageSources().mobAttack(attacker);
			target.invulnerableTime = 0;
			target.hurt(source, 8.0F);
			if (effect) {
				target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 400));
			}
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
