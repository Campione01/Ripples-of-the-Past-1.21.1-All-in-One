package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import rotp.core.api.fate.SettledNode;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.fate.FateDamageSource;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A fated effect is brought about as its node says: afterwards the subject carries the effect at the recorded strength or
 * more, or carries it no more. Where a rule of another mod turns the effect down (King Crimson's erase lets no harmful
 * effect attach to him) or cancels its removal, the node did not happen, as a death an answer avoided did not: no cause is
 * shown for it, the open recordings do not take it (the next loop's ledger would put the effect on him after all), and the
 * session counts it as void. Where the result holds without the node doing anything, because he carries the effect at that
 * strength or more already or never carried the one to be lost, it happened.
 *
 * <p>Every node here is armed at offset 10.</p>
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateDeniedEffectGameTests {
	private static final String BATCH = "jojo_ripples_fate_effect_";
	private static final int ARMED = 10;
	private static final String EFFECT = "minecraft:weakness";
	private static final ResourceLocation PICTURE = JojoMod.resLoc("gametest_effect_picture");
	/** Who the test's cause visual was shown for, in order. */
	private static final List<UUID> SHOWN = new ArrayList<>();

	static {
		FateLedger.registerCauseVisual(PICTURE, (subject, node) -> SHOWN.add(subject.getUUID()));
	}

	private FateDeniedEffectGameTests() {}

	// ---- an effect gained

	// What a rule turned down is no part of what the open recording holds: the next loop's ledger is made of it, and he would
	// carry the effect there although he did not here. It shows no cause, and the session counts it as void.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "turned_down")
	public static void aFatedEffectThatWasTurnedDownIsNeitherRecordedNorShownAndIsVoidNotApplied(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		turnDown(scene, scene.victim, pig);
		LedgerRecording recording = record(scene, "turned_down");
		LedgerSession ofPlayer = scene.apply(gained(scene.victim, 1));
		LedgerSession ofCreature = scene.apply(gained(pig, 1));
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(recording.open(), "Fixture: the recording is open");
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.WEAKNESS) && !pig.hasEffect(MobEffects.WEAKNESS),
					"Fixture: the rule turned the fated effect down for both");
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(player.isEmpty(),
					"A fated effect that was turned down was recorded as if it had happened, for the player: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(creature.isEmpty(),
					"A fated effect that was turned down was recorded as if it had happened, for the creature: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 0 && shownFor(pig.getUUID()) == 0,
					"The cause of a fated effect that was turned down was shown: " + SHOWN);
			helper.assertTrue(!ofPlayer.running() && ofPlayer.summary().applied() == 0 && ofPlayer.summary().voided() == 1,
					"A fated effect that was turned down was counted as brought about, for the player: " + ofPlayer.summary());
			helper.assertTrue(!ofCreature.running() && ofCreature.summary().applied() == 0 && ofCreature.summary().voided() == 1,
					"A fated effect that was turned down was counted as brought about, for the creature: " + ofCreature.summary());
			scene.finish();
		});
	}

	// King Crimson's passive erase: the fated death that comes due is avoided, and the erase it began lets no harmful effect
	// attach from then on, so the effect due in the same moment is turned down. Neither is part of what the loop records.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "same_moment")
	public static void anEffectDueAtTheMomentOfAnAvoidedDeathIsNotRecordedEither(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Set<LivingEntity> out = new HashSet<>();
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (event.getSource() instanceof FateDamageSource fate && event.getEntity() == scene.victim) {
				out.add(event.getEntity());
				fate.avoid();
				event.setCanceled(true);
			}
		});
		listen(scene, MobEffectEvent.Applicable.class, EventPriority.LOWEST, event -> {
			if (out.contains(event.getEntity())) {
				event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
			}
		});
		LedgerRecording recording = record(scene, "same_moment");
		LedgerSession together = fate(scene, SettledNode.death(scene.victim.getUUID(), ARMED, picture(), false), gained(scene.victim, 1));
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(scene.victim.isAlive() && out.contains(scene.victim), "Fixture: the answer avoided the fated death");
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.WEAKNESS), "Fixture: no effect attached to him once he was out");
			Ledger ledger = recording.cut();
			List<FateNode> death = nodes(ledger, scene.victim.getUUID(), FateKinds.DEATH);
			helper.assertTrue(death.isEmpty(), "Fixture: the avoided death was recorded as if it had happened: " + death);
			List<FateNode> effect = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(effect.isEmpty(),
					"An effect due at the moment of an avoided death was recorded as if it had happened: " + effect);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 0, "The cause of what did not happen was shown: " + SHOWN);
			helper.assertTrue(!together.running() && together.summary().applied() == 0 && together.summary().voided() == 2,
					"The avoided death and the effect due with it were not both counted as void: " + together.summary());
			scene.finish();
		});
	}

	// The control of both: an effect that takes hold is recorded again as itself, shown with its cause, and counted as brought
	// about.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "takes_hold")
	public static void aFatedEffectThatTakesHoldIsRecordedShownAndCountedAsBroughtAbout(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		LedgerRecording recording = record(scene, "takes_hold");
		LedgerSession ofPlayer = scene.apply(gained(scene.victim, 1));
		LedgerSession ofCreature = scene.apply(gained(pig, 1));
		helper.runAfterDelay(20, () -> {
			MobEffectInstance onPlayer = scene.victim.getEffect(MobEffects.WEAKNESS);
			MobEffectInstance onCreature = pig.getEffect(MobEffects.WEAKNESS);
			helper.assertTrue(onPlayer != null && onPlayer.getAmplifier() == 1 && onCreature != null && onCreature.getAmplifier() == 1,
					"Fixture: the fated effect was put on both: " + onPlayer + ", " + onCreature);
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(player.size() == 1 && PICTURE.equals(player.get(0).cause().ability()),
					"The fated effect that took hold was not recorded again as itself, for the player: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(creature.size() == 1 && PICTURE.equals(creature.get(0).cause().ability()),
					"The fated effect that took hold was not recorded again as itself, for the creature: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 1 && shownFor(pig.getUUID()) == 1,
					"The cause of the fated effect that took hold was not shown once for each: " + SHOWN);
			helper.assertTrue(!ofPlayer.running() && ofPlayer.summary().applied() == 1 && ofPlayer.summary().voided() == 0,
					"The fated effect that took hold was not counted as brought about, for the player: " + ofPlayer.summary());
			helper.assertTrue(!ofCreature.running() && ofCreature.summary().applied() == 1 && ofCreature.summary().voided() == 0,
					"The fated effect that took hold was not counted as brought about, for the creature: " + ofCreature.summary());
			scene.finish();
		});
	}

	// An effect he carries already at that strength or more is not put on again, yet the result the node settles holds: it
	// happened, and the next loop's ledger fates it as it did this one.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "already_stronger")
	public static void aFatedEffectHeCarriesAlreadyAtThatStrengthOrMoreStillHappened(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 2));
		pig.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1));
		LedgerRecording recording = record(scene, "already_stronger");
		LedgerSession ofPlayer = scene.apply(gained(scene.victim, 0));
		LedgerSession ofCreature = scene.apply(gained(pig, 1));
		helper.runAfterDelay(20, () -> {
			MobEffectInstance onPlayer = scene.victim.getEffect(MobEffects.WEAKNESS);
			MobEffectInstance onCreature = pig.getEffect(MobEffects.WEAKNESS);
			helper.assertTrue(onPlayer != null && onPlayer.getAmplifier() == 2 && onCreature != null && onCreature.getAmplifier() == 1,
					"Fixture: what he carried was neither lowered nor changed: " + onPlayer + ", " + onCreature);
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(player.size() == 1 && PICTURE.equals(player.get(0).cause().ability()),
					"A fated effect that he carried already at more than its strength was not recorded again as itself: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(creature.size() == 1 && PICTURE.equals(creature.get(0).cause().ability()),
					"A fated effect that he carried already at its strength was not recorded again as itself: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 1 && shownFor(pig.getUUID()) == 1,
					"The cause of a fated effect that he carried already was not shown once for each: " + SHOWN);
			helper.assertTrue(ofPlayer.summary().applied() == 1 && ofPlayer.summary().voided() == 0
					&& ofCreature.summary().applied() == 1 && ofCreature.summary().voided() == 0,
					"A fated effect that he carried already was not counted as brought about: " + ofPlayer.summary() + ", "
							+ ofCreature.summary());
			scene.finish();
		});
	}

	// What he carries is weaker than the node says, and the rule turns the stronger one down: the result of the node does not
	// hold, though he carries the effect. It is void as one he does not carry at all.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "weaker_held")
	public static void aFatedEffectTurnedDownWhereHeCarriesAWeakerOneIsVoidToo(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 0));
		pig.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 0));
		turnDown(scene, scene.victim, pig);
		LedgerRecording recording = record(scene, "weaker_held");
		LedgerSession ofPlayer = scene.apply(gained(scene.victim, 2));
		LedgerSession ofCreature = scene.apply(gained(pig, 2));
		helper.runAfterDelay(20, () -> {
			MobEffectInstance onPlayer = scene.victim.getEffect(MobEffects.WEAKNESS);
			MobEffectInstance onCreature = pig.getEffect(MobEffects.WEAKNESS);
			helper.assertTrue(onPlayer != null && onPlayer.getAmplifier() == 0 && onCreature != null && onCreature.getAmplifier() == 0,
					"Fixture: the rule kept the weaker effect on both: " + onPlayer + ", " + onCreature);
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(player.isEmpty(),
					"A fated effect that did not reach its strength was recorded as if it had happened, for the player: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(creature.isEmpty(),
					"A fated effect that did not reach its strength was recorded as if it had happened, for the creature: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 0 && shownFor(pig.getUUID()) == 0,
					"The cause of a fated effect that did not reach its strength was shown: " + SHOWN);
			helper.assertTrue(ofPlayer.summary().applied() == 0 && ofPlayer.summary().voided() == 1
					&& ofCreature.summary().applied() == 0 && ofCreature.summary().voided() == 1,
					"A fated effect that did not reach its strength was counted as brought about: " + ofPlayer.summary() + ", "
							+ ofCreature.summary());
			scene.finish();
		});
	}

	// ---- an effect lost

	// A removal a listener cancelled left him the effect: nothing was lost, so the node is no part of what the loop records.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "lost_cancelled")
	public static void aFatedEffectLostThatWasCancelledIsNeitherRecordedNorShownAndIsVoidNotApplied(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1));
		pig.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1));
		cancelRemoval(scene, scene.victim, pig);
		LedgerRecording recording = record(scene, "lost_cancelled");
		LedgerSession ofPlayer = scene.apply(lost(scene.victim));
		LedgerSession ofCreature = scene.apply(lost(pig));
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(scene.victim.hasEffect(MobEffects.WEAKNESS) && pig.hasEffect(MobEffects.WEAKNESS),
					"Fixture: the removal was cancelled for both");
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_LOST);
			helper.assertTrue(player.isEmpty(),
					"A fated removal that was cancelled was recorded as if it had happened, for the player: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.EFFECT_LOST);
			helper.assertTrue(creature.isEmpty(),
					"A fated removal that was cancelled was recorded as if it had happened, for the creature: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 0 && shownFor(pig.getUUID()) == 0,
					"The cause of a fated removal that was cancelled was shown: " + SHOWN);
			helper.assertTrue(!ofPlayer.running() && ofPlayer.summary().applied() == 0 && ofPlayer.summary().voided() == 1,
					"A fated removal that was cancelled was counted as brought about, for the player: " + ofPlayer.summary());
			helper.assertTrue(!ofCreature.running() && ofCreature.summary().applied() == 0 && ofCreature.summary().voided() == 1,
					"A fated removal that was cancelled was counted as brought about, for the creature: " + ofCreature.summary());
			scene.finish();
		});
	}

	// The control of both: a removal that goes through is recorded again as itself, shown with its cause, and counted as
	// brought about.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "lost_takes_hold")
	public static void aFatedEffectLostThatTakesHoldIsRecordedShownAndCountedAsBroughtAbout(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		scene.victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1));
		pig.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1));
		LedgerRecording recording = record(scene, "lost_takes_hold");
		LedgerSession ofPlayer = scene.apply(lost(scene.victim));
		LedgerSession ofCreature = scene.apply(lost(pig));
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.WEAKNESS) && !pig.hasEffect(MobEffects.WEAKNESS),
					"Fixture: the fated removal took the effect off both");
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_LOST);
			helper.assertTrue(player.size() == 1 && PICTURE.equals(player.get(0).cause().ability()),
					"The fated removal that took hold was not recorded again as itself, for the player: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.EFFECT_LOST);
			helper.assertTrue(creature.size() == 1 && PICTURE.equals(creature.get(0).cause().ability()),
					"The fated removal that took hold was not recorded again as itself, for the creature: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 1 && shownFor(pig.getUUID()) == 1,
					"The cause of the fated removal that took hold was not shown once for each: " + SHOWN);
			helper.assertTrue(!ofPlayer.running() && ofPlayer.summary().applied() == 1 && ofPlayer.summary().voided() == 0,
					"The fated removal that took hold was not counted as brought about, for the player: " + ofPlayer.summary());
			helper.assertTrue(!ofCreature.running() && ofCreature.summary().applied() == 1 && ofCreature.summary().voided() == 0,
					"The fated removal that took hold was not counted as brought about, for the creature: " + ofCreature.summary());
			scene.finish();
		});
	}

	// He carries no such effect now: the result of the node, that he does not carry it, holds with nothing to take off, so it
	// happened and stays in the ledger as it was.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "lost_not_carried")
	public static void aFatedEffectLostThatHeDoesNotCarryHappenedAsItsResultHolds(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = newScene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		LedgerRecording recording = record(scene, "lost_not_carried");
		LedgerSession ofPlayer = scene.apply(lost(scene.victim));
		LedgerSession ofCreature = scene.apply(lost(pig));
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.WEAKNESS) && !pig.hasEffect(MobEffects.WEAKNESS),
					"Fixture: neither carries the effect");
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.EFFECT_LOST);
			helper.assertTrue(player.size() == 1 && PICTURE.equals(player.get(0).cause().ability()),
					"A fated removal of an effect he did not carry was not recorded again as itself, for the player: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.EFFECT_LOST);
			helper.assertTrue(creature.size() == 1 && PICTURE.equals(creature.get(0).cause().ability()),
					"A fated removal of an effect he did not carry was not recorded again as itself, for the creature: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 1 && shownFor(pig.getUUID()) == 1,
					"The cause of a fated removal of an effect he did not carry was not shown once for each: " + SHOWN);
			helper.assertTrue(!ofPlayer.running() && ofPlayer.summary().applied() == 1 && ofPlayer.summary().voided() == 0
					&& !ofCreature.running() && ofCreature.summary().applied() == 1 && ofCreature.summary().voided() == 0,
					"A fated removal of an effect he did not carry was not counted as brought about: " + ofPlayer.summary() + ", "
							+ ofCreature.summary());
			scene.finish();
		});
	}

	// ---- fixtures

	private static FateAttackEvadedGameTests.Scene newScene(GameTestHelper helper) {
		SHOWN.clear();
		return new FateAttackEvadedGameTests.Scene(helper);
	}

	private static FateCause picture() {
		return FateCause.ofAbility(PICTURE);
	}

	private static long shownFor(UUID subject) {
		return SHOWN.stream().filter(subject::equals).count();
	}

	private static List<FateNode> nodes(Ledger ledger, UUID subject, ResourceLocation kind) {
		return ledger.nodes().stream().filter(node -> subject.equals(node.subject()) && node.kind().equals(kind)).toList();
	}

	private static SettledNode gained(LivingEntity subject, int amplifier) {
		CompoundTag payload = new CompoundTag();
		payload.putString("Effect", EFFECT);
		payload.putInt("Amplifier", amplifier);
		payload.putInt("Duration", 200);
		payload.putBoolean("Ambient", false);
		payload.putBoolean("Visible", true);
		payload.putBoolean("ShowIcon", true);
		return new SettledNode(subject.getUUID(), FateKinds.EFFECT_GAINED, ARMED, payload, picture(), false);
	}

	private static SettledNode lost(LivingEntity subject) {
		CompoundTag payload = new CompoundTag();
		payload.putString("Effect", EFFECT);
		return new SettledNode(subject.getUUID(), FateKinds.EFFECT_LOST, ARMED, payload, picture(), false);
	}

	private static LedgerRecording record(FateAttackEvadedGameTests.Scene scene, String name) {
		LedgerRecording recording = FateLedger.record(scene.level.getServer(),
				new LedgerRequest(JojoMod.resLoc("gametest_effect_" + name), null, null)).orElseThrow();
		scene.base.afterTest(recording::close);
		return recording;
	}

	/** One fate of all these nodes, which come due together. */
	private static LedgerSession fate(FateAttackEvadedGameTests.Scene scene, SettledNode... nodes) {
		var server = scene.level.getServer();
		LedgerSession fate = FateLedger.apply(server, FateLedger.settled(server, JojoMod.resLoc("gametest_effect_fate"), List.of(nodes)),
				ApplyRequest.plain()).orElseThrow();
		scene.base.afterTest(() -> fate.end(JojoMod.resLoc("gametest_over")));
		return fate;
	}

	/** The rule of another mod that lets this effect attach to none of these subjects, as King Crimson's erase does. */
	private static void turnDown(FateAttackEvadedGameTests.Scene scene, LivingEntity... subjects) {
		List<LivingEntity> held = List.of(subjects);
		listen(scene, MobEffectEvent.Applicable.class, EventPriority.LOWEST, event -> {
			if (held.contains(event.getEntity()) && event.getEffectInstance() != null
					&& event.getEffectInstance().getEffect().equals(MobEffects.WEAKNESS)) {
				event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
			}
		});
	}

	/** A listener that lets none of these subjects lose this effect. */
	private static void cancelRemoval(FateAttackEvadedGameTests.Scene scene, LivingEntity... subjects) {
		List<LivingEntity> held = List.of(subjects);
		listen(scene, MobEffectEvent.Remove.class, EventPriority.LOWEST, event -> {
			if (held.contains(event.getEntity()) && event.getEffect().equals(MobEffects.WEAKNESS)) {
				event.setCanceled(true);
			}
		});
	}

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}
}
