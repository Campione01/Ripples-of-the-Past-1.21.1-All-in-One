package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.SettledNode;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.fate.FateDamageSource;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateAvoidedDeathGameTests {
	private static final String BATCH = "jojo_ripples_fate_avoided_";
	private static final int ARMED = 10;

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

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}
}
