package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.fate.FateEvents;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The fate's attack as one damage transaction (revision 3, after the third review): a carry is
 * proposed on a blow that still takes a positive amount, confirmed when the blow took it, and left waiting when another
 * listener zeroed or cancelled it; a dodge evades one attack instance; ownership is read by UUID; the windows have fixed
 * edges. Every node is armed at the end of the tick whose session offset is 10 ({@link #ARMED}): a step that reads offset
 * n runs before that tick's end.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateAttackInstanceGameTests {
	private static final String BATCH = "jojo_ripples_fate_instance_";
	private static final int ARMED = 10;

	private FateAttackInstanceGameTests() {}

	// ---- EP3-01: a carry commits only on a blow that takes a positive amount after the defences and the other listeners

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "zeroed_before")
	public static void aBlowAnEarlierListenerZeroesLeavesTheCarryWaiting(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		AtomicBoolean counter = new AtomicBoolean(true);
		// a counter that takes the blow (C-Moon's gravity counter, HIGH)
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.HIGH, event -> {
			if (counter.get() && event.getEntity() == scene.victim) {
				event.setNewDamage(0.0F);
			}
		});
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 0 && fate.running(),
					"a countered blow carries nothing and leaves the carry waiting: " + scene.victim.getHealth() + " " + fate.summary());
			counter.set(false);
			scene.victim.invulnerableTime = 0;
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F && fate.summary().applied() == 1,
					"the next blow carries it: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "zeroed_after")
	public static void aBlowALaterListenerZeroesIsNotCountedDelivered(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		float[] seen = {-1.0F};
		AtomicBoolean veto = new AtomicBoolean(true);
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (event.getEntity() == scene.victim) {
				seen[0] = event.getNewDamage();
				if (veto.get()) {
					event.setNewDamage(0.0F);
				}
			}
		});
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(seen[0] == 12.0F, "the LOWEST listeners see the fated amount: " + seen[0]);
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 0,
					"a veto after fate is kept, and the carry is not counted delivered: " + fate.summary());
			veto.set(false);
			scene.victim.invulnerableTime = 0;
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F && fate.summary().applied() == 1, "the next blow carries it");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "shield")
	public static void aFullyBlockedBlowCarriesNothingAPartlyBlockedOneDoes(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		float[] blocked = {-1.0F};
		// a raised shield, as LivingEntity.hurt asks it: all of the blow, then part of it
		listen(scene, LivingShieldBlockEvent.class, EventPriority.NORMAL, event -> {
			if (event.getEntity() == scene.victim && blocked[0] >= 0.0F) {
				event.setBlocked(true);
				event.setBlockedDamage(Math.min(blocked[0], event.getOriginalBlockedDamage()));
				event.setShieldDamage(0.0F);
			}
		});
		helper.runAfterDelay(15, () -> {
			blocked[0] = 100.0F;
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 0 && fate.running(),
					"a blow the shield took whole carries nothing: " + scene.victim.getHealth() + " " + fate.summary());
			blocked[0] = 1.0F;
			scene.victim.invulnerableTime = 0;
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F && fate.summary().applied() == 1,
					"a blow the shield took part of carries it: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "cancelled")
	public static void aCancelledHitLeavesTheCarryWaiting(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		AtomicBoolean cancel = new AtomicBoolean(true);
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (cancel.get() && event.getEntity() == scene.victim) {
				event.setCanceled(true);
			}
		});
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 0, "a cancelled hit carries nothing");
			cancel.set(false);
			scene.victim.invulnerableTime = 0;
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "the next one does: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	// ---- EP3-02: the carry resolves first; the listeners that act on an outcome see the effective one; one attack, once

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "two_parts")
	public static void aDeclaredAttackOfTwoPartsCarriesOnce(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Zombie dodger = scene.mob(EntityType.ZOMBIE, 2.5, 3.5);
		ServerPlayer other = scene.base.player(3.5, 2.0, 0.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		scene.apply(SettledNode.evaded(other.getUUID(), ARMED, dodger.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> {
			// Bites the Dust's blast: an explosion part, then a piercing part, as one attack
			// its piercing part passes the hurt cooldown the first part starts
			try (FateLedger.AttackScope blast = FateLedger.attackInstance()) {
				scene.victim.hurt(scene.level.damageSources().explosion(zombie, zombie), 6.0F);
				scene.victim.invulnerableTime = 0;
				scene.victim.hurt(scene.level.damageSources().indirectMagic(zombie, zombie), 4.0F);
			}
			try (FateLedger.AttackScope blast = FateLedger.attackInstance()) {
				other.hurt(scene.level.damageSources().explosion(dodger, dodger), 6.0F);
				other.invulnerableTime = 0;
				other.hurt(scene.level.damageSources().indirectMagic(dodger, dodger), 4.0F);
			}
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F && fate.summary().applied() == 1,
					"the first part carried the injury and the second took nothing more: " + scene.victim.getHealth());
			helper.assertTrue(other.getHealth() == 20.0F, "a dodge evades the whole attack, both parts: " + other.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "held")
	public static void aHoldAfterFateSeesTheFatedDeathAndKeepsItOnce(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Pig pig = scene.mob(EntityType.PIG, 1.5, 3.5);
		LedgerSession fate = scene.apply(SettledNode.death(pig.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30));
		float[] seen = {-1.0F};
		boolean[] fated = {false};
		// Bites the Dust's hold (LOWEST): a killing blow is held at 1 health, and fate is told
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (event.getEntity() == pig) {
				seen[0] = event.getNewDamage();
				fated[0] = FateLedger.carriesDeath(pig);
				if (event.getNewDamage() >= pig.getHealth()) {
					event.setNewDamage(0.0F);
					pig.setHealth(1.0F);
					FateLedger.resultHeld(pig);
				}
			}
		});
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(pig));
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(seen[0] > pig.getMaxHealth() && fated[0],
					"the hold saw the fated death's amount, not the blow's, and was told it is fated: " + seen[0]);
			helper.assertTrue(!FateLedger.carriesDeath(pig), "outside the blow nothing is carried");
			helper.assertTrue(pig.isAlive() && pig.getHealth() == 1.0F && fate.summary().applied() == 1 && !fate.running(),
					"the held death is the carried result, once: " + fate.summary());
			scene.finish();
		});
	}

	// ---- EP3-03: a fated death is one death of the blow; no totem undoes it or is used up

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "totem")
	public static void aFatedDeathIsOneDeathAndUsesNoTotem(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Pig lethal = totem(scene.mob(EntityType.PIG, 1.5, 3.5), 4.0F);
		Pig light = totem(scene.mob(EntityType.PIG, 1.5, 1.5), 10.0F);
		Pig injured = totem(scene.mob(EntityType.PIG, 0.5, 2.5), 10.0F);
		LedgerSession lethalFate = scene.apply(SettledNode.death(lethal.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30));
		LedgerSession lightFate = scene.apply(SettledNode.death(light.getUUID(), ARMED, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30));
		scene.apply(SettledNode.injury(injured.getUUID(), ARMED, 6.0F, 10.0F, FateAttackEvadedGameTests.cause(), false)
				.carriedBy(zombie.getUUID(), 30));
		List<UUID> deaths = new ArrayList<>();
		List<String> taken = new ArrayList<>();
		listen(scene, LivingDamageEvent.Pre.class, EventPriority.LOWEST, event -> {
			if (event.getEntity() == light) {
				taken.add("pre " + event.getOriginalDamage() + "->" + event.getNewDamage());
			}
		});
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.LOWEST, event -> {
			if (event.getEntity() == light) {
				taken.add("in " + event.getSource().getMsgId() + " " + event.getAmount());
			}
		});
		listen(scene, LivingDeathEvent.class, EventPriority.LOWEST, event -> deaths.add(event.getEntity().getUUID()));
		helper.runAfterDelay(15, () -> {
			for (Pig pig : List.of(lethal, light, injured)) {
				pig.invulnerableTime = 0;
			}
			lethal.hurt(scene.level.damageSources().mobAttack(zombie), 8.0F);
			light.hurt(scene.level.damageSources().mobAttack(zombie), 1.0F);
			injured.hurt(scene.level.damageSources().mobAttack(zombie), 30.0F);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(!lethal.isAlive() && lethal.getMainHandItem().is(Items.TOTEM_OF_UNDYING),
					"a killing blow that carries the fated death: dead, the totem unused");
			helper.assertTrue(!light.isAlive() && light.getMainHandItem().is(Items.TOTEM_OF_UNDYING),
					"a light blow that carries it: dead, the totem unused: alive " + light.isAlive() + ", health " + light.getHealth()
							+ ", hand " + light.getMainHandItem() + ", " + lightFate.summary() + "; the killing one " + lethalFate.summary()
							+ "; its damage " + taken);
			helper.assertTrue(injured.isAlive() && injured.getHealth() == 6.0F && injured.getMainHandItem().is(Items.TOTEM_OF_UNDYING),
					"a killing blow that carries an injury: the injury, no death, no totem: " + injured.getHealth());
			helper.assertTrue(deaths.stream().filter(lethal.getUUID()::equals).count() == 1
					&& deaths.stream().filter(light.getUUID()::equals).count() == 1 && !deaths.contains(injured.getUUID()),
					"one death each: " + deaths);
			scene.finish();
		});
	}

	// ---- EP3-04: a dodge evades exactly one attack instance

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "one_instance")
	public static void aDodgeEvadesOneInstanceOfEachForm(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Creeper creeper = scene.mob(EntityType.CREEPER, 3.5, 2.5);
		Skeleton skeleton = scene.mob(EntityType.SKELETON, 4.5, 4.5);
		// apart from him: the blasts at the second do not reach him
		ServerPlayer second = scene.base.player(-7.5, 2.0, 2.5);
		ServerPlayer third = scene.base.player(3.5, 2.0, -5.5);
		scene.unprotect(second);
		scene.unprotect(third);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, zombie.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		scene.apply(SettledNode.evaded(second.getUUID(), ARMED, creeper.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		scene.apply(SettledNode.evaded(third.getUUID(), ARMED, skeleton.getUUID(), 20, 40, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(15, () -> {
			// two blows in one tick, past the hurt cooldown: two instances
			helper.assertTrue(!FateLedger.evadedThisTick(scene.victim), "Fixture: nothing evaded yet");
			scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 4.0F);
			// what pushes or answers a blow it dealt is told the blow was evaded (King Crimson's ground strikes, R3-12)
			helper.assertTrue(FateLedger.evadedThisTick(scene.victim), "the evaded blow is known as evaded in its tick");
			scene.victim.invulnerableTime = 0;
			scene.victim.hurt(scene.level.damageSources().mobAttack(zombie), 4.0F);
			// two blasts of one creeper in one tick
			scene.level.explode(creeper, second.getX() - 1.5, second.getY(), second.getZ(), 1.5F, Level.ExplosionInteraction.NONE);
			helper.assertTrue(second.getHealth() == 20.0F && second.getDeltaMovement().lengthSqr() < 1.0E-6,
					"the first blast evaded, its damage and its push: " + second.getDeltaMovement());
			second.invulnerableTime = 0;
			scene.level.explode(creeper, second.getX() - 1.5, second.getY(), second.getZ(), 1.5F, Level.ExplosionInteraction.NONE);
			helper.assertTrue(second.getDeltaMovement().lengthSqr() > 1.0E-4, "the second blast pushes him");
			// a shot of the skeleton's; its next shot, a tick later, is another attack (what one caster adds in one tick is
			// one volley, R3-03)
			scene.shootFrom(skeleton, third, scene.spot(3.5, -11.5));
		});
		Arrow[] next = new Arrow[1];
		helper.runAfterDelay(16, () -> next[0] = scene.shootFrom(skeleton, third, scene.spot(5.5, -8.5)));
		// that next arrow's hit, as it lands
		helper.runAfterDelay(17, () -> third.hurt(scene.level.damageSources().arrow(next[0], skeleton), 4.0F));
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(scene.victim.getHealth() == 16.0F, "the first blow evaded, the second landed: " + scene.victim.getHealth());
			helper.assertTrue(second.getHealth() < 20.0F, "the first blast evaded, the second landed: " + second.getHealth());
			helper.assertTrue(third.getHealth() < 20.0F, "the first shot passed, the second hit: " + third.getHealth());
			scene.finish();
		});
	}

	// ---- EP3-05: the real attack's own life; no commit on a cancelled join; TNT at its blast

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "longer_shot")
	public static void aShotThatTookAMeleeDodgeStaysHarmlessForItsFlight(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Skeleton skeleton = scene.mob(EntityType.SKELETON, 11.5, 2.5);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, skeleton.getUUID(), 20, 0,
				FateAttackEvadedGameTests.cause()));
		Arrow[] arrow = new Arrow[1];
		// a slow arrow: about ten ticks in flight, where the dodge foresaw a blow
		helper.runAfterDelay(15, () -> arrow[0] = scene.shootAtSpeed(skeleton, scene.victim, 1.0F));
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 1,
					"the shot is the attack and stays harmless to him past one tick: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "join_veto")
	public static void aShotWhoseJoinIsCancelledSpendsNoDodge(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Skeleton skeleton = scene.mob(EntityType.SKELETON, 4.5, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, skeleton.getUUID(), 20, 40, FateAttackEvadedGameTests.cause()));
		AtomicBoolean veto = new AtomicBoolean(true);
		// after fate's own join listener (LOWEST, and registered after it): fate saw the join before it was refused
		listen(scene, EntityJoinLevelEvent.class, EventPriority.LOWEST, event -> {
			if (veto.get() && event.getEntity() instanceof Arrow) {
				event.setCanceled(true);
			}
		});
		helper.runAfterDelay(15, () -> scene.shoot(skeleton));
		helper.runAfterDelay(17, () -> {
			veto.set(false);
			scene.victim.hurt(scene.level.damageSources().mobAttack(skeleton), 4.0F);
		});
		helper.runAfterDelay(18, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F, "the shot never added left the dodge for the blow: "
					+ scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "tnt")
	public static void primedTntTakesTheDodgeAtItsBlast(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie owner = scene.mob(EntityType.ZOMBIE, 4.5, 4.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, owner.getUUID(), 30, 0, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(12, () -> scene.tnt(owner, scene.spot(1.5, 3.5), 10));
		helper.runAfterDelay(24, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && scene.victim.getDeltaMovement().lengthSqr() < 1.0E-6,
					"the blast of his TNT was the attack, evaded: " + scene.victim.getHealth());
			scene.tnt(owner, scene.spot(1.5, 3.5), 2);
		});
		helper.runAfterDelay(28, () -> {
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "the next blast lands");
			scene.finish();
		});
	}

	// ---- EP3-06: ownership by UUID

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "owner_gone")
	public static void aShotWhoseShooterIsGoneIsStillHis(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Skeleton shooter = scene.mob(EntityType.SKELETON, 9.5, 2.5);
		Skeleton stranger = scene.mob(EntityType.SKELETON, 9.5, 4.5);
		ServerPlayer control = scene.base.player(1.5, 2.0, 4.5);
		scene.unprotect(control);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		scene.apply(SettledNode.evaded(control.getUUID(), ARMED, shooter.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(5, () -> {
			// loosed before the dodges are armed, so that only the arrow's owner UUID ties it to him when it arrives; then
			// the shooter's body leaves the level
			scene.shootAtSpeed(shooter, scene.victim, 1.0F);
			scene.shootAtSpeed(stranger, control, 1.0F);
			shooter.discard();
		});
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F, "his shot passed after he was gone: " + scene.victim.getHealth());
			helper.assertTrue(control.getHealth() < 20.0F, "another shooter's shot is no attack of his: " + control.getHealth());
			scene.finish();
		});
	}

	// ---- EP3-07: effects keep their shot; a beneficial one never spends a dodge; an ineffective one lands no affliction

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "splash")
	public static void theMatchedPotionsSplashIsEvadedAndOthersTakeIt(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Witch witch = scene.mob(EntityType.WITCH, 6.5, 2.5);
		Pig pig = scene.mob(EntityType.PIG, 1.5, 3.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, witch.getUUID(), 30, 40, FateAttackEvadedGameTests.cause()));
		scene.level.setBlockAndUpdate(scene.base.at(0, 2, 2), Blocks.STONE.defaultBlockState());
		scene.level.setBlockAndUpdate(scene.base.at(0, 3, 2), Blocks.STONE.defaultBlockState());
		helper.runAfterDelay(15, () -> scene.throwPotion(witch, Vec3.atCenterOf(scene.base.at(0, 2, 2)).add(0.6, 0.3, 0.0)));
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.POISON), "the matched potion's splash is evaded");
			helper.assertTrue(pig.hasEffect(MobEffects.POISON), "the pig beside him takes it as ever");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "beneficial")
	public static void aHelpfulEffectSpendsNoDodge(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Witch witch = scene.mob(EntityType.WITCH, 2.5, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, witch.getUUID(), 20, 0, FateAttackEvadedGameTests.cause()));
		helper.runAfterDelay(13, () -> scene.victim.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 40, 0), witch));
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(witch), 4.0F));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.hasEffect(MobEffects.REGENERATION) && scene.victim.getHealth() == 20.0F,
					"the help is given and the dodge is left for the attack: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "refresh")
	public static void anIneffectiveRefreshLandsNoAffliction(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Witch witch = scene.mob(EntityType.WITCH, 2.5, 2.5);
		scene.victim.addEffect(new MobEffectInstance(MobEffects.POISON, 400, 2));
		CompoundTag payload = new CompoundTag();
		payload.putString("Effect", "minecraft:weakness");
		payload.putInt("Amplifier", 0);
		payload.putInt("Duration", 100);
		LedgerSession fate = scene.apply(new SettledNode(scene.victim.getUUID(), FateKinds.EFFECT_GAINED, ARMED, payload,
				FateAttackEvadedGameTests.cause(), false).carriedBy(witch.getUUID(), 30));
		helper.runAfterDelay(15, () -> scene.victim.addEffect(new MobEffectInstance(MobEffects.POISON, 40, 0), witch));
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(!scene.victim.hasEffect(MobEffects.WEAKNESS) && fate.summary().applied() == 0,
					"a weaker poison over his stronger one changed nothing: the affliction still waits: " + fate.summary());
			scene.victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 40, 0), witch);
		});
		helper.runAfterDelay(19, () -> {
			helper.assertTrue(scene.victim.hasEffect(MobEffects.WEAKNESS) && fate.summary().applied() == 1,
					"a new harmful effect of the witch's lands it: " + fate.summary());
			scene.finish();
		});
	}

	// ---- EP3-10: the server's permission at acceptance and at the fallback

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "pvp")
	public static void aPlayerTheServerForbidsHarmingIsNotHarmedByFate(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		ServerPlayer attacker = scene.base.player(3.5, 2.0, 2.5);
		ServerPlayer teammate = scene.base.player(1.5, 2.0, 4.5);
		scene.unprotect(teammate);
		var server = scene.level.getServer();
		boolean pvp = server.isPvpAllowed();
		scene.base.afterTest(() -> server.setPvpAllowed(pvp));
		server.setPvpAllowed(true);
		PlayerTeam team = scene.level.getScoreboard().addPlayerTeam("fate_peace_" + Math.abs(helper.testInfo.hashCode() % 10000));
		scene.base.afterTest(() -> scene.level.getScoreboard().removePlayerTeam(team));
		LedgerSession forbidden = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(attacker.getUUID(), 30));
		LedgerSession peace = scene.apply(SettledNode.injury(teammate.getUUID(), ARMED, 8.0F, 20.0F,
				FateAttackEvadedGameTests.cause(), false).carriedBy(attacker.getUUID(), 30));
		// an effect is given by no blow the server could refuse: only fate's own check keeps it from him
		ServerPlayer afflicted = scene.base.player(3.5, 2.0, 4.5);
		scene.unprotect(afflicted);
		CompoundTag weakness = new CompoundTag();
		weakness.putString("Effect", "minecraft:weakness");
		weakness.putInt("Amplifier", 0);
		weakness.putInt("Duration", 100);
		LedgerSession spared = scene.apply(new SettledNode(afflicted.getUUID(), FateKinds.EFFECT_GAINED, ARMED, weakness,
				FateAttackEvadedGameTests.cause(), false).carriedBy(attacker.getUUID(), 30));
		helper.runAfterDelay(12, () -> {
			server.setPvpAllowed(false);
			team.setAllowFriendlyFire(false);
			scene.level.getScoreboard().addPlayerToTeam(attacker.getScoreboardName(), team);
			scene.level.getScoreboard().addPlayerToTeam(teammate.getScoreboardName(), team);
		});
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().playerAttack(attacker), 4.0F));
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && forbidden.summary().voided() == 1,
					"PvP off: no blow, and no fallback: " + scene.victim.getHealth() + " " + forbidden.summary());
			helper.assertTrue(teammate.getHealth() == 20.0F && peace.summary().voided() == 1,
					"a teammate without friendly fire: no fallback: " + teammate.getHealth() + " " + peace.summary());
			helper.assertTrue(!afflicted.hasEffect(MobEffects.WEAKNESS) && spared.summary().voided() == 1,
					"PvP off: no fated effect of his either: " + spared.summary());
			scene.finish();
		});
	}

	// ---- EP3-11: a death fate brings about ends every fate of that subject, his next incarnation included

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "died_once")
	public static void aFatedDeathEndsTheSubjectsOtherFates(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		UUID subject = scene.victim.getUUID();
		LedgerSession death = scene.apply(SettledNode.death(subject, 5, FateAttackEvadedGameTests.cause(), false));
		LedgerSession later = scene.apply(SettledNode.injury(subject, 12, 8.0F, 20.0F, FateAttackEvadedGameTests.cause(), false));
		ServerPlayer[] reborn = new ServerPlayer[1];
		helper.runAfterDelay(7, () -> {
			helper.assertTrue(!scene.victim.isAlive() && death.summary().applied() == 1, "the fated death came");
			reborn[0] = scene.level.getServer().getPlayerList().respawn(scene.victim, false, Entity.RemovalReason.KILLED);
		});
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(reborn[0].getHealth() == reborn[0].getMaxHealth() && later.summary().voided() == 1,
					"the other fate of the dead does not touch him born again: " + reborn[0].getHealth() + " " + later.summary());
			scene.finish();
		});
	}

	// ---- EP3-12: a fate that does not reach across a timeline's end ends at its barrier

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "barrier")
	public static void aBarrierEndsAFateThatDoesNotReachAcrossIt(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Pig first = scene.mob(EntityType.PIG, 1.5, 3.5);
		Pig second = scene.mob(EntityType.PIG, 1.5, 1.5);
		var server = scene.level.getServer();
		LedgerSession bound = FateLedger.apply(server, FateLedger.settled(server, JojoMod.resLoc("gametest_barrier_bound"),
				List.of(SettledNode.injury(first.getUUID(), 30, 2.0F, 10.0F, FateAttackEvadedGameTests.cause(), false))),
				ApplyRequest.plain().voidingAtBarrier()).orElseThrow();
		LedgerSession free = FateLedger.apply(server, FateLedger.settled(server, JojoMod.resLoc("gametest_barrier_free"),
				List.of(SettledNode.injury(second.getUUID(), 30, 2.0F, 10.0F, FateAttackEvadedGameTests.cause(), false))),
				ApplyRequest.plain()).orElseThrow();
		scene.base.afterTest(() -> {
			bound.end(JojoMod.resLoc("gametest_over"));
			free.end(JojoMod.resLoc("gametest_over"));
		});
		helper.runAfterDelay(5, () -> {
			WorldHistory.barrier(server, JojoMod.resLoc("gametest_timeline_end"));
			helper.assertTrue(!bound.running() && JojoMod.resLoc("gametest_timeline_end").equals(bound.endCause())
					&& bound.summary().voided() == 1 && free.running(), "only the fate bound to the timeline ended: " + bound.summary());
			scene.finish();
		});
	}

	// ---- EP3-16: only the server's thread moves a fate

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "thread")
	public static void onlyTheServerThreadMovesAFate(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(14, () -> {
			boolean[] off = new boolean[1];
			Thread other = new Thread(() -> {
				off[0] = FateLedger.carriesBlow(scene.victim, scene.level.damageSources().mobAttack(zombie));
				FateEvents.onEffectGiven(new MobEffectEvent.Added(scene.victim, null,
						new MobEffectInstance(MobEffects.POISON, 40, 0), zombie));
			}, "fate-gametest-other-thread");
			other.start();
			try {
				other.join(5000);
			}
			catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			helper.assertTrue(!off[0], "another thread is told nothing of the server's fate");
			helper.assertTrue(FateLedger.carriesBlow(scene.victim, scene.level.damageSources().mobAttack(zombie)),
					"the server thread is told");
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "the carry was untouched by the other thread: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	// ---- EP3-17: the window's edges

	@GameTest(template = "empty", timeoutTicks = 90, batch = BATCH + "edge_leaves")
	public static void anAttackerPresentAtTheWindowsLastTickDeals(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie stays = scene.mob(EntityType.ZOMBIE, 3.5, 2.5);
		Zombie comes = scene.mob(EntityType.ZOMBIE, 3.5, 3.5);
		ServerPlayer second = scene.base.player(1.5, 2.0, 4.5);
		scene.unprotect(second);
		comes.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(2.0);
		LedgerSession leaving = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(stays.getUUID(), 30));
		LedgerSession arriving = scene.apply(SettledNode.injury(second.getUUID(), ARMED, 8.0F, 20.0F,
				FateAttackEvadedGameTests.cause(), false).carriedBy(comes.getUUID(), 30));
		scene.base.when(() -> leaving.offset() >= ARMED + 31, 80, "the tick after the window's last", () -> {
			// the window's last tick was offset 40: one present then deals it, one that came only now does not
			stays.discard();
			comes.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(32.0);
			helper.runAfterDelay(3, () -> {
				helper.assertTrue(scene.victim.getHealth() == 8.0F, "present at the last tick: dealt: " + scene.victim.getHealth());
				helper.assertTrue(second.getHealth() == 20.0F && arriving.summary().voided() == 1,
						"come only after it: void: " + second.getHealth());
				scene.finish();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 90, batch = BATCH + "edge_dodge")
	public static void aDodgeWindowEndsAtItsLastTick(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, zombie.getUUID(), 20, 0,
				FateAttackEvadedGameTests.cause()));
		scene.base.when(() -> fate.offset() >= ARMED + 21, 60, "the tick after the dodge's last", () -> {
			helper.assertTrue(fate.summary().voided() == 1, "void at the end of its last tick: " + fate.summary());
			zombie.doHurtTarget(scene.victim);
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "the blow after it lands");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 120, batch = GameTestBatches.HELD_TIME_STOP_FATE_WINDOW)
	public static void aTimeStopHoldingHimPausesTheWindow(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 3.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		GameTestTimeStops.Held[] held = new GameTestTimeStops.Held[1];
		scene.base.when(() -> fate.offset() >= ARMED + 25, 60, "five ticks before the window's end", () -> {
			held[0] = GameTestTimeStops.hold(helper, new net.minecraft.world.level.ChunkPos(scene.victim.blockPosition()), 1, 400);
			helper.runAfterDelay(15, () -> {
				helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().applied() == 0,
						"held by the stop: his window waits, nothing dealt past its nominal end: " + scene.victim.getHealth());
				held[0].release();
				helper.runAfterDelay(10, () -> {
					helper.assertTrue(scene.victim.getHealth() == 8.0F, "after the stop the window's rest runs out and it is dealt");
					scene.finish();
				});
			});
		});
	}

	// EP3-12: the fallback is a real blow: a shield like Made in Heaven's cinematic one (UniverseGameEvents, incoming
	// damage HIGH: cancelled unless it bypasses invulnerability) stops it, and then the carry is void.
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "shielded_fallback")
	public static void aShieldThatStopsEveryBlowStopsTheFallback(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 3.5, 2.5);
		LedgerSession fate = scene.apply(FateAttackEvadedGameTests.injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		listen(scene, LivingIncomingDamageEvent.class, EventPriority.HIGH, event -> {
			if (event.getEntity() == scene.victim
					&& !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				event.setCanceled(true);
			}
		});
		scene.base.when(() -> fate.offset() >= ARMED + 31, 60, "the tick after the window's last", () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().voided() == 1 && fate.summary().applied() == 0,
					"the shielded fallback dealt nothing and the carry is void: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	// EP3-12: a plain rewind (Bites the Dust's) is no barrier: a fate bound to its timeline goes on across it and its node
	// happens at its moment.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "rewind_keeps")
	public static void aPlainRewindKeepsAFateBoundToItsTimeline(GameTestHelper helper) {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		Pig pig = scene.mob(EntityType.PIG, 1.5, 3.5);
		UUID pigId = pig.getUUID();
		var server = scene.level.getServer();
		rotp.core.api.history.ChainSession chain = rotp.core.api.history.WorldHistory.openChain(server,
				rotp.core.api.history.ChainRequest.of(JojoMod.resLoc("gametest_fate_rewind_keeps"), 6, 2)
						.withRange(rotp.core.api.history.WholeWorldRequest.Range.ALL_LOADED)).session();
		scene.base.track(chain);
		LedgerSession bound = FateLedger.apply(server, FateLedger.settled(server, JojoMod.resLoc("gametest_rewind_bound"),
				List.of(SettledNode.injury(pigId, 20, 3.0F, 10.0F, FateAttackEvadedGameTests.cause(), false))),
				ApplyRequest.plain().voidingAtBarrier()).orElseThrow();
		scene.base.afterTest(() -> bound.end(JojoMod.resLoc("gametest_over")));
		String[] failure = new String[1];
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(chain.landingAge() >= 6, "Fixture: the chain can rewind: " + chain.landingAge());
			WorldHistory.runAtSafePoint(server, () -> {
				rotp.core.api.history.RewindTransaction rewind = chain.prepareRewind(rotp.core.api.history.RewindRequest.EVERYTHING);
				if (!rewind.run()) {
					failure[0] = "the chain's rewind did not run: " + rewind.refusal();
					return;
				}
				rotp.core.api.history.WholeWorldSession landing = chain.takeLanding();
				if (landing != null) {
					scene.base.track(landing);
				}
			});
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(failure[0] == null, String.valueOf(failure[0]));
			helper.assertTrue(bound.running(), "the rewind ended the fate bound to its timeline: " + bound.endCause());
			scene.base.when(() -> bound.offset() >= 21, 40, "the node's moment", () -> {
				LivingEntity hit = (LivingEntity) scene.level.getEntity(pigId);
				helper.assertTrue(hit != null && hit.getHealth() == 3.0F && bound.summary().applied() == 1,
						"its node happened at its moment: " + (hit == null ? "gone" : hit.getHealth()) + " " + bound.summary());
				scene.finish();
			});
		});
	}

	// ---- fixtures

	private static Pig totem(Pig pig, float health) {
		pig.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		pig.setHealth(health);
		return pig;
	}

	private static <T extends Event> void listen(FateAttackEvadedGameTests.Scene scene, Class<T> type, EventPriority priority,
			Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
		scene.base.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
	}
}
