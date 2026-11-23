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

	// ---- EP3-02: the carry resolves first; the listeners that act on an outcome see the effective one; one attack, once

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
				.carriedBy(zombie.getUUID(), 30, 4.0F));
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
					"a killing blow capped by an injury: the 4 recorded, no death, no totem: " + injured.getHealth());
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

	// ---- EP3-10: the server's permission at acceptance and at the fallback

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

	// ---- EP3-17: the window's edges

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
