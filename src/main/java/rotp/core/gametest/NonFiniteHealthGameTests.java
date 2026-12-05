package rotp.core.gametest;

import java.util.function.Consumer;

import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.NonFiniteGuard;
import rotp.core.mechanics.resolve.ResolveCounter;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Skeleton;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * UC-D28: a player's health became NaN twice, and neither a blow, {@code /kill} nor a relog ended it.
 *
 * <p>First a fated death: fate deals Float.MAX_VALUE in the name of whoever did it then, a bonus of that attacker (the
 * Saint's Corpse's one hit in ten, half as much again) made it Infinity, and the armour step's Infinity - Infinity made
 * the blow NaN. Then the save: its health was repaired by hand and its absorption left NaN, so the next blow's
 * absorption step made that blow NaN.</p>
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NonFiniteHealthGameTests {
	private static final String BATCH = "jojo_ripples_non_finite_health_";

	private NonFiniteHealthGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "fated_death")
	public static void aFatedDeathThatABonusMultipliesStillKills(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		var server = scene.level.getServer();
		boolean pvp = server.isPvpAllowed();
		scene.base.afterTest(() -> server.setPvpAllowed(pvp));
		server.setPvpAllowed(true);
		ServerPlayer attacker = scene.base.player(3.5, 2.0, 2.5);
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.NORMAL, event -> {
			if (event.getSource().getEntity() == attacker) {
				event.setAmount(event.getAmount() * 1.5F);
			}
		});
		LedgerSession death = scene.apply(SettledNode.death(scene.victim.getUUID(), 5,
				FateAttackEvadedGameTests.cause().withAttacker(attacker), false));
		helper.runAfterDelay(7, () -> {
			float health = scene.victim.getHealth();
			float absorption = scene.victim.getAbsorptionAmount();
			helper.assertTrue(Float.isFinite(health) && Float.isFinite(absorption),
					"UC-D28: the multiplied fated death left health " + health + " and absorption " + absorption);
			helper.assertTrue(scene.victim.isDeadOrDying() && death.summary().applied() == 1,
					"the fated death did not come: health " + health + ", " + death.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "saved_absorption")
	public static void savedAbsorptionThatIsNoNumberDoesNotReachHealth(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Skeleton archer = scene.mob(EntityType.SKELETON, 4.5, 2.5);
		// the recovered save: health set back to 20 by hand, the absorption beside it left as it was
		CompoundTag saved = scene.victim.saveWithoutId(new CompoundTag());
		saved.putFloat("Health", 20.0F);
		saved.putFloat("AbsorptionAmount", Float.NaN);
		scene.victim.load(saved);
		scene.unprotect(scene.victim);
		helper.assertTrue(scene.victim.getHealth() == 20.0F, "Fixture: he logs in at 20: " + scene.victim.getHealth());
		scene.shoot(archer);
		scene.base.when(() -> scene.victim.getHealth() != 20.0F, 40, "the arrow hit him", () -> {
			float health = scene.victim.getHealth();
			float absorption = scene.victim.getAbsorptionAmount();
			helper.assertTrue(Float.isFinite(health) && health < 20.0F && health > 0.0F,
					"UC-D28: an ordinary arrow on the recovered save left health " + health);
			helper.assertTrue(absorption == 0.0F, "the saved absorption was read as none: " + absorption);
			scene.finish();
		});
	}

	private enum Meddling { NONE, INCOMING, PRE, REDUCTION, HEAL, BONUS }

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "guard")
	public static void anAmountThatIsNoNumberIsRefusedAndLoggedOncePerSource(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		ServerPlayer victim = scene.victim;
		Pig pig = scene.mob(EntityType.PIG, 3.5, 3.5);
		DamageSource generic = scene.level.damageSources().generic();
		Meddling[] meddling = {Meddling.NONE};
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.NORMAL, event -> {
			switch (meddling[0]) {
				case INCOMING -> event.setAmount(Float.NaN);
				case REDUCTION -> event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> Float.NaN);
				case BONUS -> event.setAmount(event.getAmount() * 1.5F);
				default -> {}
			}
		});
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.NORMAL, event -> {
			if (meddling[0] == Meddling.PRE) {
				event.setNewDamage(Float.NaN);
			}
		});
		listen(scene, LivingHealEvent.class, EventPriority.NORMAL, event -> {
			if (meddling[0] == Meddling.HEAL) {
				event.setAmount(Float.NaN);
			}
		});
		helper.runAfterDelay(2, () -> {
			boolean taken = victim.hurt(generic, Float.NaN) | victim.hurt(generic, Float.POSITIVE_INFINITY)
					| victim.hurt(generic, Float.NEGATIVE_INFINITY);
			helper.assertTrue(!taken && victim.getHealth() == 20.0F, "a blow that is no number was taken: " + victim.getHealth());

			// a listener's amount that is no number is refused: the blow of 3 stays 3
			float expected = 20.0F;
			for (Meddling stage : new Meddling[] {Meddling.INCOMING, Meddling.PRE, Meddling.REDUCTION}) {
				meddling[0] = stage;
				victim.invulnerableTime = 0;
				victim.hurt(generic, 3.0F);
				expected -= 3.0F;
				helper.assertTrue(victim.getHealth() == expected, stage + ": the blow of 3 left " + victim.getHealth());
			}
			// a killing blow that a bonus multiplies past the largest float stays killing
			meddling[0] = Meddling.BONUS;
			pig.hurt(generic, Float.MAX_VALUE);
			helper.assertTrue(pig.isDeadOrDying() && Float.isFinite(pig.getHealth()), "the multiplied killing blow left " + pig.getHealth());
			meddling[0] = Meddling.NONE;

			victim.setHealth(Float.NaN);
			victim.setHealth(Float.POSITIVE_INFINITY);
			victim.setHealth(Float.NEGATIVE_INFINITY);
			victim.heal(Float.NaN);
			helper.assertTrue(victim.getHealth() == expected, "health that is no number was set: " + victim.getHealth());
			meddling[0] = Meddling.HEAL;
			victim.heal(2.0F);
			meddling[0] = Meddling.NONE;
			expected += 2.0F;
			helper.assertTrue(victim.getHealth() == expected, "the heal of 2 left " + victim.getHealth());

			victim.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(20.0);
			victim.setAbsorptionAmount(4.0F);
			victim.setAbsorptionAmount(Float.NaN);
			helper.assertTrue(victim.getAbsorptionAmount() == 4.0F, "absorption that is no number was set: " + victim.getAbsorptionAmount());
			victim.invulnerableTime = 0;
			victim.hurt(generic, 3.0F);
			helper.assertTrue(victim.getAbsorptionAmount() == 1.0F && victim.getHealth() == expected,
					"the absorption took the blow of 3: " + victim.getAbsorptionAmount() + ", health " + victim.getHealth());

			// the same place in code is logged once, however often it hands such an amount over
			long refused = NonFiniteGuard.refused();
			int logged = NonFiniteGuard.loggedSources();
			for (int time = 0; time < 3; time++) {
				setNoNumber(victim);
			}
			helper.assertTrue(NonFiniteGuard.refused() == refused + 3 && NonFiniteGuard.loggedSources() == logged + 1,
					"three from one place: refused " + (NonFiniteGuard.refused() - refused) + ", logged "
							+ (NonFiniteGuard.loggedSources() - logged));
			scene.finish();
		});
	}

	private static void setNoNumber(LivingEntity entity) {
		entity.setHealth(Float.NaN);
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "saved_health")
	public static void savedHealthThatIsNoNumberIsReadAsFullHealth(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		ServerPlayer victim = scene.victim;
		Pig pig = scene.mob(EntityType.PIG, 3.5, 3.5);
		victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
		victim.setHealth(120.0F);
		// what the server wrote for him in UC-D28
		CompoundTag saved = victim.saveWithoutId(new CompoundTag());
		saved.putFloat("Health", Float.NaN);
		saved.putFloat("AbsorptionAmount", Float.NaN);
		long repaired = NonFiniteGuard.refused();
		victim.load(saved);
		scene.unprotect(victim);
		helper.assertTrue(victim.getHealth() == 200.0F && victim.getAbsorptionAmount() == 0.0F,
				"UC-D28: saved NaN was read as health " + victim.getHealth() + ", absorption " + victim.getAbsorptionAmount());
		helper.assertTrue(NonFiniteGuard.refused() == repaired + 2, "each repair is logged: " + (NonFiniteGuard.refused() - repaired));

		CompoundTag savedPig = pig.saveWithoutId(new CompoundTag());
		savedPig.putFloat("Health", Float.NaN);
		pig.load(savedPig);
		helper.assertTrue(pig.getHealth() == pig.getMaxHealth(), "a creature's saved NaN was read as " + pig.getHealth());

		ResolveCounter resolve = new ResolveCounter();
		CompoundTag savedResolve = resolve.writeNBT();
		savedResolve.putFloat("HpOnGettingAttacked", Float.NaN);
		resolve.readNBT(savedResolve);
		helper.assertTrue(!resolve.hpOnGettingAttacked.isPresent(), "the Resolve boost kept the saved NaN");

		// and he can die again
		victim.hurt(scene.level.damageSources().genericKill(), Float.MAX_VALUE);
		helper.assertTrue(victim.isDeadOrDying(), "the repaired player did not die of /kill: " + victim.getHealth());
		scene.finish();
	}

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}
}
