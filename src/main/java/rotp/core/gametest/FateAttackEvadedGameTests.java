package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The lasting nodes of an attack (Epitaph revision 3): an evasion ({@link FateKinds#ATTACK_EVADED}) makes the first
 * attack of its attacker in its window do nothing to its subject once, whatever its form; a carried result ({@link
 * FateKinds#CARRIED_BY}) is dealt by its attacker's own blow, or at the window's end while the attacker is there, and
 * is void otherwise.
 *
 * <p>Every node here is armed at offset 10: it comes due at the end of the tick whose offset is 10, and its window
 * runs from there.</p>
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateAttackEvadedGameTests {
	private static final String BATCH = "jojo_ripples_fate_attack_";
	private static final int ARMED = 10;

	private FateAttackEvadedGameTests() {}

	// ---- evasions

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "arrow")
	public static void aForeseenDodgeMakesTheRealArrowPass(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Skeleton shooter = scene.mob(EntityType.SKELETON, 4.5, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 20, 40, cause()));
		Arrow[] arrow = new Arrow[1];
		helper.runAfterDelay(15, () -> arrow[0] = scene.shoot(shooter));
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && scene.victim.getDeltaMovement().lengthSqr() < 1.0E-6,
					"the foreseen dodge: the real arrow does nothing to him: " + scene.victim.getHealth());
			helper.assertTrue(arrow[0].getX() < scene.victim.getX() - 0.5 || arrow[0].isRemoved() && !scene.stuckIn(),
					"it flew on past him");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "diverged")
	public static void aDivergedAttackerVoidsTheDodge(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Skeleton shooter = scene.mob(EntityType.SKELETON, 4.5, 2.5);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 20, 40, cause()));
		helper.runAfterDelay(33, () -> helper.assertTrue(!fate.running() && fate.summary().voided() == 1,
				"no attack in the window: the dodge is void and the fate is over: " + fate.summary()));
		helper.runAfterDelay(45, () -> scene.shoot(shooter));
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "the attack after the window hits him");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "erase")
	public static void anEraseEndsTheDodge(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Skeleton shooter = scene.mob(EntityType.SKELETON, 4.5, 2.5);
		LedgerSession fate = scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 20, 40, cause()));
		helper.runAfterDelay(12, () -> fate.exempt(scene.victim.getUUID(), JojoMod.resLoc("gametest_erase")));
		helper.runAfterDelay(15, () -> scene.shoot(shooter));
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "out of the fate, the arrow hits him");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "other")
	public static void aDodgeIsOnlyFromItsAttacker(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Skeleton shooter = scene.mob(EntityType.SKELETON, 4.5, 2.5);
		Skeleton other = scene.mob(EntityType.SKELETON, 4.5, 1.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 20, 40, cause()));
		helper.runAfterDelay(15, () -> scene.shoot(other));
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "another skeleton's arrow hits him");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "blast")
	public static void aBlastForeseenToMissDoesNotTouchHim(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Creeper creeper = scene.mob(EntityType.CREEPER, 2.5, 2.5);
		Creeper another = scene.mob(EntityType.CREEPER, 2.5, 3.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, creeper.getUUID(), 20, 0, cause()));
		helper.runAfterDelay(15, () -> scene.level.explode(creeper, creeper.getX(), creeper.getY(), creeper.getZ(), 3.0F,
				Level.ExplosionInteraction.NONE));
		helper.runAfterDelay(16, () -> helper.assertTrue(scene.victim.getHealth() == 20.0F
				&& scene.victim.getDeltaMovement().lengthSqr() < 1.0E-6, "the foreseen blast neither hurts nor pushes him"));
		helper.runAfterDelay(20, () -> scene.level.explode(another, another.getX(), another.getY(), another.getZ(), 3.0F,
				Level.ExplosionInteraction.NONE));
		helper.runAfterDelay(22, () -> {
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "another creeper's blast hurts him");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "melee")
	public static void anEvadedMeleeBlowDoesNothingOnce(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		ItemStack armour = new ItemStack(Items.IRON_CHESTPLATE);
		scene.victim.setItemSlot(EquipmentSlot.CHEST, armour);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, zombie.getUUID(), 20, 0, cause()));
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && scene.victim.hurtTime == 0
					&& scene.victim.getDeltaMovement().lengthSqr() < 1.0E-6 && armour.getDamageValue() == 0,
					"the evaded blow lands on nothing: no damage, flash, push or wear");
			helper.assertTrue(scene.sounds().contains(SoundEvents.PLAYER_ATTACK_NODAMAGE.getLocation().toString()),
					"the swing at nothing is heard: " + scene.sounds());
		});
		helper.runAfterDelay(35, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(37, () -> {
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "the next blow lands as it would");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "stand")
	public static void anEvadedStandBlowDoesNothingOnce(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = scene.spot(3.5, 2.5);
		user.moveTo(at.x, at.y, at.z, 90.0F, 0.0F);
		helper.assertTrue(scene.level.addFreshEntity(user), "Fixture: the Stand user");
		scene.afterwards(user);
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		StandPower power = PowerClass.STAND.attachGet(user);
		helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Fixture: Star Platinum out");
		StandEntity stand = power.getSummonedStandEntity();
		scene.cleanups.add(() -> {
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
		});
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, user.getUUID(), 20, 0, cause()));
		DamageSource punch = new DamageSource(scene.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
				.getHolderOrThrow(ModDamageTypes.STAND_ATTACK), stand);
		helper.runAfterDelay(15, () -> scene.victim.hurt(punch, 4.0F));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F, "the Stand's first punch in the window does nothing");
			// a barrage's next punch, the next tick
			scene.victim.invulnerableTime = 0;
			scene.victim.hurt(punch, 4.0F);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(scene.victim.getHealth() == 16.0F, "its next punch lands: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "form")
	public static void theFormIsNoCondition(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		// the cow is on the far side of the skeleton: its arrow flies away from him
		Skeleton shooter = scene.mob(EntityType.SKELETON, 6.5, 2.5);
		Cow cow = scene.mob(EntityType.COW, 9.5, 2.5);
		scene.apply(SettledNode.evaded(scene.victim.getUUID(), ARMED, shooter.getUUID(), 30, 40, cause()));
		// an arrow at somebody else in the window does not take the dodge
		helper.runAfterDelay(13, () -> scene.shootAt(shooter, cow));
		helper.runAfterDelay(15, () -> scene.victim.hurt(scene.level.damageSources().mobAttack(shooter), 4.0F));
		helper.runAfterDelay(16, () -> helper.assertTrue(scene.victim.getHealth() == 20.0F,
				"the first attack on him in the window, a blow where an arrow was foreseen, is the one evaded"));
		helper.runAfterDelay(20, () -> scene.shoot(shooter));
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(scene.victim.getHealth() < 20.0F, "the dodge is spent: the arrow after it hits him");
			scene.finish();
		});
	}

	// ---- carried results

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "carried_blow")
	public static void aCarriedInjuryRidesOnTheAttackersBlow(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		LedgerSession fate = scene.apply(injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F && scene.victim.hurtTime > 0,
					"the zombie's own blow leaves him at the recorded health: " + scene.victim.getHealth());
			helper.assertTrue(fate.summary().applied() == 1, "the node is brought about: " + fate.summary());
		});
		helper.runAfterDelay(30, () -> zombie.doHurtTarget(scene.victim));
		helper.runAfterDelay(32, () -> {
			helper.assertTrue(scene.victim.getHealth() < 8.0F, "its next blow is its own: " + scene.victim.getHealth());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "carried_end")
	public static void aCarriedInjuryLandsAtTheWindowsEndWhileTheAttackerIsThere(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 3.5, 2.5);
		scene.apply(injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(39, () -> helper.assertTrue(scene.victim.getHealth() == 20.0F, "not before the window's end"));
		helper.runAfterDelay(42, () -> {
			helper.assertTrue(scene.victim.getHealth() == 8.0F, "the zombie is there: the result lands: " + scene.victim.getHealth());
			helper.assertTrue(scene.victim.getDeltaMovement().x < 0.0, "pushed away from the zombie's side");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "carried_dead")
	public static void aCarriedResultIsVoidWhenItsAttackerIsDead(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 3.5, 2.5);
		LedgerSession fate = scene.apply(injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(12, () -> zombie.kill());
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().voided() == 1 && !fate.running(),
					"a dead attacker never strikes: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "carried_away")
	public static void aCarriedResultIsVoidWhenItsAttackerIsAway(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 4.5, 2.5);
		// it can attack no farther than two blocks: three away, it is out of reach of him
		zombie.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(2.0);
		LedgerSession fate = scene.apply(injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(scene.victim.getHealth() == 20.0F && fate.summary().voided() == 1,
					"an attacker beyond its reach never strikes: " + scene.victim.getHealth() + " " + fate.summary());
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "carried_death")
	public static void aCarriedDeathFollowsTheBlow(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Cow cow = scene.mob(EntityType.COW, 1.5, 3.5);
		scene.apply(SettledNode.death(cow.getUUID(), ARMED, cause(), false).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(14, () -> helper.assertTrue(cow.isAlive(), "not before its blow"));
		helper.runAfterDelay(15, () -> zombie.doHurtTarget(cow));
		helper.runAfterDelay(16, () -> {
			helper.assertTrue(!cow.isAlive(), "the blow carried its death");
			scene.finish();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "carried_known")
	public static void aBlowThatCarriesFateIsKnownToItsAnswerers(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, 2.5, 2.5);
		Zombie other = scene.mob(EntityType.ZOMBIE, 2.5, 3.5);
		scene.apply(injury(scene.victim, 8.0F).carriedBy(zombie.getUUID(), 30));
		helper.runAfterDelay(9, () -> helper.assertTrue(!FateLedger.carriesBlow(scene.victim, scene.level.damageSources().mobAttack(zombie)),
				"not before the node is armed"));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(FateLedger.carriesBlow(scene.victim, scene.level.damageSources().mobAttack(zombie))
					&& !FateLedger.carriesBlow(scene.victim, scene.level.damageSources().mobAttack(other)),
					"the zombie's blow carries the fated injury, the other's does not");
			zombie.doHurtTarget(scene.victim);
		});
		helper.runAfterDelay(17, () -> {
			helper.assertTrue(!FateLedger.carriesBlow(scene.victim, scene.level.damageSources().mobAttack(zombie)),
					"once dealt, no blow carries it any more");
			scene.finish();
		});
	}

	// ---- fixtures

	static FateCause cause() {
		return FateCause.ofAbility(JojoMod.resLoc("gametest_epitaph"));
	}

	static SettledNode injury(ServerPlayer victim, float healthAfter) {
		return SettledNode.injury(victim.getUUID(), ARMED, healthAfter, 20.0F, cause(), false);
	}

	static final class Scene {
		final GameTestHelper helper;
		final WorldHistoryScene base;
		final ServerLevel level;
		final ServerPlayer victim;
		final List<Runnable> cleanups = new ArrayList<>();
		private final List<Entity> made = new ArrayList<>();

		Scene(GameTestHelper helper) {
			this.helper = helper;
			this.base = new WorldHistoryScene(helper);
			this.level = helper.getLevel();
			base.floor(2);
			Difficulty difficulty = level.getServer().getWorldData().getDifficulty();
			if (difficulty == Difficulty.PEACEFUL) {
				level.getServer().setDifficulty(Difficulty.NORMAL, true);
				base.afterTest(() -> level.getServer().setDifficulty(difficulty, true));
			}
			victim = base.player(1.5, 2.0, 2.5);
			unprotect(victim);
			victim.setHealth(20.0F);
			victim.setDeltaMovement(Vec3.ZERO);
			base.afterTest(() -> {
				cleanups.forEach(Runnable::run);
				made.forEach(Entity::discard);
			});
		}

		// a survival player who has lost the join protection a real player loses in its connection tick
		void unprotect(ServerPlayer player) {
			player.setGameMode(GameType.SURVIVAL);
			try {
				java.lang.reflect.Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
				protection.setAccessible(true);
				protection.setInt(player, 0);
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
			}
		}

		Vec3 spot(double x, double z) {
			BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			return new Vec3(origin.getX() + x, origin.getY() + 2.0, origin.getZ() + z);
		}

		<T extends Mob> T mob(EntityType<T> type, double x, double z) {
			T mob = type.create(level);
			helper.assertTrue(mob != null, "Fixture: " + type);
			Vec3 at = spot(x, z);
			mob.moveTo(at.x, at.y, at.z, 90.0F, 0.0F);
			mob.setNoAi(true);
			mob.setNoGravity(true);
			mob.setPersistenceRequired();
			helper.assertTrue(level.addFreshEntity(mob), "Fixture: could not add " + type);
			made.add(mob);
			return mob;
		}

		void afterwards(Entity entity) {
			made.add(entity);
		}

		LedgerSession apply(SettledNode node) {
			var server = level.getServer();
			LedgerSession fate = FateLedger.apply(server, FateLedger.settled(server, JojoMod.resLoc("gametest_attack"), List.of(node)),
					ApplyRequest.plain()).orElseThrow();
			base.afterTest(() -> fate.end(JojoMod.resLoc("gametest_over")));
			return fate;
		}

		Arrow shoot(LivingEntity shooter) {
			return shootAt(shooter, victim);
		}

		// an arrow straight at the target's middle, no spread: the room's aim is not what is tested
		Arrow shootAt(LivingEntity shooter, Entity target) {
			Arrow arrow = new Arrow(level, shooter, new ItemStack(Items.ARROW), null);
			Vec3 from = shooter.getEyePosition();
			Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
			arrow.setPos(from.x, from.y, from.z);
			arrow.setNoGravity(true);
			Vec3 along = to.subtract(from);
			arrow.shoot(along.x, along.y, along.z, 1.6F, 0.0F);
			level.addFreshEntity(arrow);
			made.add(arrow);
			return arrow;
		}

		// an arrow of the shooter's from that place straight at the target's middle
		Arrow shootFrom(LivingEntity shooter, Entity target, Vec3 from) {
			Arrow arrow = new Arrow(level, shooter, new ItemStack(Items.ARROW), null);
			Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
			arrow.setPos(from.x, from.y + 1.0, from.z);
			arrow.setNoGravity(true);
			Vec3 along = to.subtract(arrow.position());
			arrow.shoot(along.x, along.y, along.z, 1.6F, 0.0F);
			level.addFreshEntity(arrow);
			made.add(arrow);
			return arrow;
		}

		Arrow shootAtSpeed(LivingEntity shooter, Entity target, float speed) {
			Arrow arrow = new Arrow(level, shooter, new ItemStack(Items.ARROW), null);
			Vec3 from = shooter.getEyePosition();
			Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
			arrow.setPos(from.x, from.y, from.z);
			arrow.setNoGravity(true);
			Vec3 along = to.subtract(from);
			arrow.shoot(along.x, along.y, along.z, speed, 0.0F);
			level.addFreshEntity(arrow);
			made.add(arrow);
			return arrow;
		}

		net.minecraft.world.entity.item.PrimedTnt tnt(LivingEntity owner, Vec3 at, int fuse) {
			net.minecraft.world.entity.item.PrimedTnt tnt = new net.minecraft.world.entity.item.PrimedTnt(level, at.x, at.y, at.z, owner);
			tnt.setFuse(fuse);
			tnt.setDeltaMovement(Vec3.ZERO);
			level.addFreshEntity(tnt);
			made.add(tnt);
			return tnt;
		}

		// a splash potion of poison the thrower throws at that place
		net.minecraft.world.entity.projectile.ThrownPotion throwPotion(LivingEntity thrower, Vec3 at) {
			net.minecraft.world.entity.projectile.ThrownPotion potion = new net.minecraft.world.entity.projectile.ThrownPotion(level, thrower);
			potion.setItem(net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.SPLASH_POTION,
					net.minecraft.world.item.alchemy.Potions.STRONG_POISON));
			Vec3 from = thrower.getEyePosition();
			potion.setPos(from.x, from.y, from.z);
			potion.setNoGravity(true);
			Vec3 along = at.subtract(from);
			potion.shoot(along.x, along.y, along.z, 0.8F, 0.0F);
			level.addFreshEntity(potion);
			made.add(potion);
			return potion;
		}

		boolean stuckIn() {
			return victim.getArrowCount() > 0;
		}

		List<String> sounds() {
			List<String> heard = new ArrayList<>();
			for (var packet : base.sentToPlayers) {
				if (packet instanceof ClientboundSoundPacket sound) {
					sound.getSound().unwrapKey().ifPresent(key -> heard.add(key.location().toString()));
				}
			}
			return heard;
		}

		void finish() {
			helper.succeed();
		}
	}
}
