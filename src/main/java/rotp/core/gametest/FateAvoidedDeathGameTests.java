package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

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
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.fate.FateDamageSource;
import rotp.core.subsystems.fate.FateRuntime;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A fated death is forced on its subject even where a listener cancels the hit, unless an answer that took him out of the
 * world for the moment (King Crimson's passive Time Erase) declared the hit avoided with {@link FateDamageSource#avoid()}: then
 * he is alive and whole. A hit that is only cancelled still kills him.
 *
 * <p>What a loop records is what happened in it: a fated death that stands comes again into the open recordings, as itself,
 * with its cause shown; one that an answer avoided did not happen, so it is neither recorded nor shown, and the next loop's
 * ledger does not fate it a second time.</p>
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateAvoidedDeathGameTests {
	private static final String BATCH = "jojo_ripples_fate_avoided_";
	private static final int ARMED = 10;
	private static final ResourceLocation PICTURE = JojoMod.resLoc("gametest_avoided_picture");
	/** Who the test's cause visual was shown for, in order. */
	private static final List<UUID> SHOWN = new ArrayList<>();

	static {
		FateLedger.registerCauseVisual(PICTURE, (subject, node) -> SHOWN.add(subject.getUUID()));
	}

	private FateAvoidedDeathGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "avoided")
	public static void aFatedDeathThatAnAnswerAvoidedLeavesItsSubjectAliveAndWhole(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		List<LivingEntity> hit = new ArrayList<>();
		List<LivingEntity> died = new ArrayList<>();
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (event.getSource() instanceof FateDamageSource fate && (event.getEntity() == scene.victim || event.getEntity() == pig)) {
				hit.add(event.getEntity());
				fate.avoid();
				event.setCanceled(true);
			}
		});
		listen(scene, LivingDeathEvent.class, EventPriority.LOWEST, event -> {
			if (FateLedger.isFate(event.getSource())) {
				died.add(event.getEntity());
			}
		});
		scene.apply(SettledNode.death(scene.victim.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false));
		scene.apply(SettledNode.death(pig.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(hit.size() == 2 && hit.contains(scene.victim) && hit.contains(pig),
					"Fixture: the fated deaths did not reach the answer as hits: " + hit);
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getHealth() == scene.victim.getMaxHealth(),
					"The player whose fated death an answer avoided is not alive and whole: health " + scene.victim.getHealth()
							+ ", alive " + scene.victim.isAlive());
			helper.assertTrue(pig.isAlive() && pig.getHealth() == pig.getMaxHealth(),
					"The creature whose fated death an answer avoided is not alive and whole: health " + pig.getHealth()
							+ ", alive " + pig.isAlive());
			helper.assertTrue(died.isEmpty(), "A death was announced for fated deaths that were avoided: " + died);
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "cancelled")
	public static void aFatedDeathThatAnAnswerOnlyCancelledStillKillsItsSubject(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		List<LivingEntity> hit = new ArrayList<>();
		List<LivingEntity> died = new ArrayList<>();
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (event.getSource() instanceof FateDamageSource && (event.getEntity() == scene.victim || event.getEntity() == pig)) {
				hit.add(event.getEntity());
				event.setCanceled(true);
			}
		});
		listen(scene, LivingDeathEvent.class, EventPriority.LOWEST, event -> {
			if (FateLedger.isFate(event.getSource())) {
				died.add(event.getEntity());
			}
		});
		scene.apply(SettledNode.death(scene.victim.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false));
		scene.apply(SettledNode.death(pig.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(hit.size() == 2 && hit.contains(scene.victim) && hit.contains(pig),
					"Fixture: the fated deaths did not reach the answer as hits: " + hit);
			helper.assertTrue(scene.victim.isDeadOrDying() && pig.isDeadOrDying(),
					"A fated death that was only cancelled did not stand: player dead " + scene.victim.isDeadOrDying()
							+ ", creature dead " + pig.isDeadOrDying());
			helper.assertTrue(died.size() == 2 && died.contains(scene.victim) && died.contains(pig),
					"The cancelled fated deaths were not carried out as deaths: " + died);
			scene.finish();
		});
	}

	// ---- what the loop records

	// The death an answer avoided is no part of what the open recording holds: the next loop's ledger is made of it, and a
	// death that did not happen would be fated a second time. A real death later in the loop is recorded as any other.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "recorded_avoided")
	public static void anAvoidedFatedDeathIsNoPartOfWhatTheLoopRecords(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		answer(scene, true, pig, hit -> {});
		LedgerRecording recording = record(scene, "avoided_recorded");
		scene.apply(SettledNode.death(scene.victim.getUUID(), ARMED, picture(), false));
		scene.apply(SettledNode.death(pig.getUUID(), ARMED, picture(), false));
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(scene.victim.isAlive() && pig.isAlive(), "Fixture: the answer avoided both fated deaths");
			helper.assertTrue(recording.open(), "Fixture: the recording is open");
			pig.invulnerableTime = 0;
			pig.hurt(scene.level.damageSources().generic(), 100.0F);
		});
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(pig.isDeadOrDying(), "Fixture: the creature died for real");
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.DEATH);
			helper.assertTrue(player.isEmpty(), "The player's avoided death was recorded as if it had happened: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.DEATH);
			helper.assertTrue(creature.size() == 1 && !PICTURE.equals(creature.get(0).cause().ability())
					&& ResourceLocation.withDefaultNamespace("generic").equals(creature.get(0).cause().damageType()),
					"Only the creature's real death is recorded, not the fated one an answer avoided: " + creature);
			scene.finish();
		});
	}

	// What an avoided death did not do is not shown either: the picture of its cause would stand where the one who took
	// himself out of the world is not. The session counts it as void: nothing was brought about.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "shown_avoided")
	public static void anAvoidedFatedDeathShowsNoCauseVisualAndIsVoidNotApplied(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		answer(scene, true, pig, hit -> {});
		LedgerSession ofPlayer = scene.apply(SettledNode.death(scene.victim.getUUID(), ARMED, picture(), false));
		LedgerSession ofCreature = scene.apply(SettledNode.death(pig.getUUID(), ARMED, picture(), false));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isAlive() && pig.isAlive(), "Fixture: the answer avoided both fated deaths");
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 0 && shownFor(pig.getUUID()) == 0,
					"The cause of a death that was avoided was shown: " + SHOWN);
			helper.assertTrue(!ofPlayer.running() && ofPlayer.summary().applied() == 0 && ofPlayer.summary().voided() == 1,
					"The avoided death of the player was counted as brought about: " + ofPlayer.summary());
			helper.assertTrue(!ofCreature.running() && ofCreature.summary().applied() == 0 && ofCreature.summary().voided() == 1,
					"The avoided death of the creature was counted as brought about: " + ofCreature.summary());
			scene.finish();
		});
	}

	// The control of both: a death that stands, though a listener cancelled the hit, is recorded again as itself, shown with
	// its cause, and counted as brought about.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "recorded_stands")
	public static void aFatedDeathThatStandsIsRecordedShownAndCountedAsBroughtAbout(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Pig pig = scene.mob(EntityType.PIG, 2.5, 2.5);
		answer(scene, false, pig, hit -> {});
		LedgerRecording recording = record(scene, "stands_recorded");
		LedgerSession ofPlayer = scene.apply(SettledNode.death(scene.victim.getUUID(), ARMED, picture(), false));
		LedgerSession ofCreature = scene.apply(SettledNode.death(pig.getUUID(), ARMED, picture(), false));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(scene.victim.isDeadOrDying() && pig.isDeadOrDying(), "Fixture: both fated deaths stood");
			Ledger ledger = recording.cut();
			List<FateNode> player = nodes(ledger, scene.victim.getUUID(), FateKinds.DEATH);
			helper.assertTrue(player.size() == 1 && PICTURE.equals(player.get(0).cause().ability()),
					"The death that stood was not recorded again as itself, for the player: " + player);
			List<FateNode> creature = nodes(ledger, pig.getUUID(), FateKinds.DEATH);
			helper.assertTrue(creature.size() == 1 && PICTURE.equals(creature.get(0).cause().ability()),
					"The death that stood was not recorded again as itself, for the creature: " + creature);
			helper.assertTrue(shownFor(scene.victim.getUUID()) == 1 && shownFor(pig.getUUID()) == 1,
					"The cause of a death that stood was not shown once for each: " + SHOWN);
			helper.assertTrue(!ofPlayer.running() && ofPlayer.summary().applied() == 1 && ofPlayer.summary().voided() == 0,
					"The player's death that stood was not counted as brought about: " + ofPlayer.summary());
			helper.assertTrue(!ofCreature.running() && ofCreature.summary().applied() == 1 && ofCreature.summary().voided() == 0,
					"The creature's death that stood was not counted as brought about: " + ofCreature.summary());
			scene.finish();
		});
	}

	// What the answer did to his data in the hit it avoided (it spent its own state) is the fate's doing, as for any node: it
	// is no change of his own for the next look, and so no node of the record.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "avoided_data")
	public static void whatAnAnswerChangedInHisDataWhileAvoidingADeathIsNoChangeOfHisOwn(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		String attachment = "jojo_ripples:stands_got_from_arrow";
		// the game test has only the core's own attachments: a plain one stands for another mod's
		FateRuntime.setModDataFilterForTest(attachment::equals);
		scene.base.afterTest(() -> FateRuntime.setModDataFilterForTest(null));
		scene.victim.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 3);
		answer(scene, true, null, hit -> hit.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 5));
		LedgerRecording recording = record(scene, "avoided_data");
		scene.apply(SettledNode.death(scene.victim.getUUID(), ARMED, picture(), false));
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(scene.victim.isAlive() && scene.victim.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW) == 5,
					"Fixture: the answer avoided the death and changed his data: " + scene.victim.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW));
			List<FateNode> data = nodes(recording.cut(), scene.victim.getUUID(), FateKinds.MOD_DATA);
			helper.assertTrue(data.isEmpty(), "What the answer changed in his data in the hit it avoided was recorded as his own change: " + data);
			scene.finish();
		});
	}

	// ---- fixtures

	private static FateCause picture() {
		return FateCause.ofAbility(PICTURE);
	}

	private static long shownFor(UUID subject) {
		return SHOWN.stream().filter(subject::equals).count();
	}

	private static List<FateNode> nodes(Ledger ledger, UUID subject, ResourceLocation kind) {
		return ledger.nodes().stream().filter(node -> subject.equals(node.subject()) && node.kind().equals(kind)).toList();
	}

	private static LedgerRecording record(FateAttackEvadedGameTests.Scene scene, String name) {
		LedgerRecording recording = FateLedger.record(scene.level.getServer(),
				new LedgerRequest(JojoMod.resLoc("gametest_fate_" + name), null, null)).orElseThrow();
		scene.base.afterTest(recording::close);
		return recording;
	}

	/**
	 * The answer of whatever meets the fated death of the scene's player (and the creature, if given): the hit is cancelled,
	 * and declared avoided when {@code avoids}; {@code onHit} is what the answer does besides.
	 */
	private static void answer(FateAttackEvadedGameTests.Scene scene, boolean avoids, Pig creature, Consumer<LivingEntity> onHit) {
		SHOWN.clear();
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (event.getSource() instanceof FateDamageSource fate && (event.getEntity() == scene.victim || event.getEntity() == creature)) {
				onHit.accept(event.getEntity());
				if (avoids) {
					fate.avoid();
				}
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
