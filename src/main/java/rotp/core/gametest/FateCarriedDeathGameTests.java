package rotp.core.gametest;

import java.util.function.Consumer;

import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The carried death, kept for the fates of other sources (none of Epitaph's: under the owner's rule of 2026-11-22 an
 * Epitaph ledger sets none): Bites the Dust's hold answers it through {@code FateLedger.carriesDeath} and {@code resultHeld}.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateCarriedDeathGameTests {
	private static final String BATCH = "jojo_ripples_fate_death_";
	private static final int ARMED = 10;

	private FateCarriedDeathGameTests() {}

	// a blow an earlier listener zeroed (C-Moon's) carries no death; the attacker's next blow does
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "zeroed")
	public static void aZeroedBlowCarriesNoDeath(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Pig pig = scene.mob(EntityType.PIG, 1.5, 3.5);
		LedgerSession fate = scene.apply(SettledNode.death(pig.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30));
		boolean[] zero = {true};
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.HIGH, event -> {
			if (zero[0] && event.getEntity() == pig) {
				event.setNewDamage(0.0F);
			}
		});
		helper.runAfterDelay(15, () -> {
			pig.hurt(scene.level.damageSources().mobAttack(zombie), 2.0F);
			helper.assertTrue(pig.isAlive() && fate.summary().applied() == 0, "the zeroed blow carried the death: " + fate.summary());
			zero[0] = false;
			pig.invulnerableTime = 0;
			pig.hurt(scene.level.damageSources().mobAttack(zombie), 1.0F);
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(!pig.isAlive() && fate.summary().applied() == 1, "the next blow did not carry it: " + fate.summary());
			scene.finish();
		});
	}

	// a death a hold took (Bites the Dust's, LOWEST) is the attack's one result: its later parts take nothing more
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "held_parts")
	public static void aHeldDeathsLaterPartsTakeNothing(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Pig pig = scene.mob(EntityType.PIG, 1.5, 3.5);
		LedgerSession fate = scene.apply(SettledNode.death(pig.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30));
		// it holds a death once, as Bites the Dust's hold does
		boolean[] held = {false};
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (!held[0] && event.getEntity() == pig && event.getNewDamage() >= pig.getHealth()) {
				held[0] = true;
				event.setNewDamage(0.0F);
				pig.setHealth(1.0F);
				FateLedger.resultHeld(pig);
			}
		});
		helper.runAfterDelay(15, () -> {
			try (FateLedger.AttackScope blast = FateLedger.attackInstance()) {
				pig.hurt(scene.level.damageSources().explosion(zombie, zombie), 4.0F);
				pig.invulnerableTime = 0;
				pig.hurt(scene.level.damageSources().indirectMagic(zombie, zombie), 4.0F);
			}
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(pig.isAlive() && pig.getHealth() == 1.0F && fate.summary().applied() == 1,
					"held at 1 by the first part, the second took something: " + pig.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	// a fate's blow is the attacker's: a teammate's wolf, where friendly fire is off, carries no death to him
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "teammate")
	public static void aTeammatesWolfCarriesNoDeath(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		ServerPlayer owner = scene.base.player(3.5, 2.0, 2.5);
		Wolf wolf = scene.mob(EntityType.WOLF, 2.5, 2.5);
		wolf.tame(owner);
		PlayerTeam team = scene.level.getScoreboard().addPlayerTeam("fate_wolf_" + Math.abs(helper.testInfo.hashCode() % 10000));
		scene.base.afterTest(() -> scene.level.getScoreboard().removePlayerTeam(team));
		team.setAllowFriendlyFire(false);
		scene.level.getScoreboard().addPlayerToTeam(owner.getScoreboardName(), team);
		scene.level.getScoreboard().addPlayerToTeam(scene.victim.getScoreboardName(), team);
		LedgerSession fate = scene.apply(SettledNode.death(scene.victim.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(wolf.getUUID(), 30));
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(wolf), 2.0F));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.isAlive() && fate.summary().applied() == 0,
					"the teammate's wolf carried his death: alive " + scene.victim.isAlive() + ", " + fate.summary());
			scene.finish();
		});
	}

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}
}
