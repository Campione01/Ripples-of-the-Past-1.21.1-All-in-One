package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.hierophant.HGEmeraldEntity;
import rotp.core.impl.stands.magiciansred.MRCrossfireHurricaneEntity;
import rotp.core.impl.stands.magiciansred.MRRedBindEntity;
import rotp.core.impl.stands.starplatinum.SPStarFingerEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHitVisibilityGameTests {
	private static final String BATCH = "stand_hit_visibility";
	private static final String AFTERWARDS = "The creature could take the hidden Stand as its target after the hit";

	private StandHitVisibilityGameTests() {}

	private static final class User extends Player {
		boolean spectator;
		User(ServerLevel level) {
			super(level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "stand-visibility"));
		}
		@Override public boolean isCreative() { return false; }
		@Override public boolean isSpectator() { return spectator; }
	}

	private static final class Witness extends Cow {
		StandEntity attacker;
		Entity direct;
		boolean visible;
		boolean enemy;
		/** What a creature of another mod asks once super.hurt is over, to choose its target. */
		boolean enemyAfterwards;
		Runnable duringHit;

		Witness(ServerLevel level) {
			super(EntityType.COW, level);
			setNoAi(true);
		}

		@Override public boolean hurt(DamageSource source, float amount) {
			if (!(source.getEntity() instanceof StandEntity stand)) return false;
			direct = source.getDirectEntity();
			attacker = stand;
			visible = stand.canBeSeenByAnyone();
			enemy = canAttack(stand);
			if (duringHit != null) duringHit.run();
			boolean hit = visible && enemy && super.hurt(source, amount);
			enemyAfterwards = canAttack(stand);
			return hit;
		}

		@Override public boolean isInvulnerableTo(DamageSource source) {
			if (source.getDirectEntity() instanceof MRRedBindEntity && source.getEntity() instanceof StandEntity stand) {
				return !canAttack(stand);
			}
			return super.isInvulnerableTo(source);
		}
	}

	/** A user with a summoned Stand and a creature in front of it. The compatibility tests use it as well. */
	public static final class Scene implements AutoCloseable {
		final User user;
		public final StandEntity stand;
		public final ServerLevel level;
		final Witness mob;
		public final DamageSource source;

		public Scene(GameTestHelper helper) {
			this(helper, ModStands.STAR_PLATINUM.get());
		}

		public Scene(GameTestHelper helper, EntityStandType type) {
			level = helper.getLevel();
			user = new User(level);
			mob = new Witness(level);
			var feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			user.setYHeadRot(0);
			try {
				helper.assertTrue(level.addFreshEntity(user), "Could not place the user");
				user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
				var power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Cannot grant Stand");
				power.setResolveLevel(4);
				helper.assertTrue(type.summon(user, power), "Cannot summon Stand");
				stand = power.getSummonedStandEntity();
				stand.summonLockTicks = 0;
				stand.gradualSummonWeaknessTicks = 0;
				stand.moveTo(feet.x, feet.y, feet.z + 1.1, 0, 0);
				stand.setYHeadRot(0);
				power.setStamina(power.getMaxStamina());
				mob.setPos(feet.add(0, 0, 3));
				helper.assertTrue(level.addFreshEntity(mob), "Could not place the witness");
				source = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK), stand);
			}
			catch (RuntimeException | Error failed) {
				close();
				throw failed;
			}
		}

		public void hidden(GameTestHelper helper) {
			helper.assertTrue(!stand.canBeSeenByAnyone() && !stand.canBeSeenAsEnemy()
					&& !TargetingConditions.forCombat().ignoreLineOfSight().test(mob, stand),
					"The mob can select the hidden Stand outside the hit");
		}

		@Override public void close() {
			mob.discard();
			GameTestPlayers.discardAfterFailedSetup(user);
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void punchPassesEnemyGate(GameTestHelper helper) { strike(helper, "punch"); }

	@GameTest(template = "empty", batch = BATCH)
	public static void barragePassesEnemyGate(GameTestHelper helper) { strike(helper, "barrage"); }

	@GameTest(template = "empty", batch = BATCH)
	public static void crossfireExplosionPassesEnemyGate(GameTestHelper helper) {
		try (var scene = new Scene(helper, ModStands.MAGICIANS_RED.get())) {
			var shot = new MRCrossfireHurricaneEntity(scene.stand, scene.level);
			try {
				scene.mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
				scene.mob.setHealth(100);
				scene.mob.setOldPosAndRot();
				shot.setPos(scene.mob.position());
				var source = DamageUtil.make(scene.level, ModDamageTypes.STAND_EXPLOSION_FIRE, shot, shot.getOwner());
				// Run the normal blast's exposure, damage and knockback pass without a preceding contact hit.
				var blast = new MRCrossfireHurricaneEntity.CrossfireHurricaneExplosion(scene.level, shot, source,
						shot.getX(), shot.getY(), shot.getZ(), 3, true, Explosion.BlockInteraction.KEEP) {
					void detonate() { hurtEntities(List.of(scene.mob)); }
				};
				scene.hidden(helper);
				blast.detonate();
				helper.assertTrue(scene.mob.attacker == scene.stand && scene.mob.direct == shot
						&& scene.mob.visible && scene.mob.enemy && scene.mob.getHealth() == 57,
						"Crossfire lost its source or its 43 damage at the centre: " + scene.mob.getHealth());
				helper.assertTrue(!scene.mob.enemyAfterwards, AFTERWARDS);
				scene.hidden(helper);
			}
			finally { shot.discard(); }
		}
		helper.succeed();
	}

	// A creature that checks the attacker inside vanilla hurt, without a pre-super gate.
	private static final class ImmunityWitness extends Cow {
		Runnable duringCheck;

		ImmunityWitness(ServerLevel level) {
			super(EntityType.COW, level);
		}

		@Override public boolean isInvulnerableTo(DamageSource source) {
			if (duringCheck != null) {
				Runnable once = duringCheck;
				duringCheck = null;
				once.run();
			}
			if (source.getEntity() instanceof StandEntity stand && !canAttack(stand)) return true;
			return super.isInvulnerableTo(source);
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void directHurtScopesStandVisibility(GameTestHelper helper) {
		try (var outer = new Scene(helper); var inner = new Scene(helper, ModStands.HIEROPHANT_GREEN.get())) {
			var shot = new Emerald(inner);
			var first = new ImmunityWitness(outer.level);
			var second = new ImmunityWitness(outer.level);
			var third = new ImmunityWitness(outer.level);
			try {
				var projectile = DamageUtil.make(inner.level, ModDamageTypes.STAND_PROJECTILE, shot, inner.stand);
				float before = first.getHealth();
				float nestedBefore = second.getHealth();
				first.duringCheck = () -> {
					inner.hidden(helper);
					helper.assertTrue(third.hurt(outer.source, 1), "The blow passed on was refused");
					second.duringCheck = () -> outer.hidden(helper);
					helper.assertTrue(second.hurt(projectile, 2), "Nested direct projectile was refused");
					inner.hidden(helper);
					helper.assertTrue(outer.stand.canBeSeenAsEnemy(), "Nested direct call lost the outer Stand");
				};
				helper.assertTrue(first.hurt(outer.source, 1) && first.getHealth() == before - 1
						&& second.getHealth() == nestedBefore - 2, "Direct Stand damage did not reach both creatures");
				outer.hidden(helper);
				var stop = new IllegalStateException("Interrupted direct hurt");
				second.duringCheck = () -> {
					helper.assertTrue(inner.stand.canBeSeenAsEnemy(), "Missing window in immunity check");
					throw stop;
				};
				try {
					second.hurt(projectile, 2);
					helper.fail("Expected interrupted direct hurt");
				}
				catch (IllegalStateException e) {
					if (e != stop) throw e;
				}
				inner.hidden(helper);
				helper.assertTrue(!outer.mob.hurt(outer.source, 1), "The base window leaked into the pre-super check");
			}
			finally {
				first.discard();
				second.discard();
				third.discard();
				shot.discard();
			}
		}
		helper.succeed();
	}

	public static final class Emerald extends HGEmeraldEntity {
		public Emerald(Scene scene) { super(scene.stand, scene.level); }
		public boolean hit(Entity target) { return hurtTarget(target, getOwner()); }
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void emeraldKeepsItsOwnerThroughNestedHits(GameTestHelper helper) {
		try (var scene = new Scene(helper, ModStands.HIEROPHANT_GREEN.get()); var inner = new Scene(helper)) {
			var emerald = new Emerald(scene);
			try {
				float before = scene.mob.getHealth();
				scene.mob.duringHit = () -> {
					inner.hidden(helper);
					inner.mob.duringHit = () -> scene.hidden(helper);
					helper.assertTrue(inner.stand.hurtWithStandAttack(inner.mob, inner.source, 1), "Nested punch refused");
					helper.assertTrue(scene.stand.canBeSeenAsEnemy(), "Nested punch lost the emerald's owner");
				};
				helper.assertTrue(emerald.hit(scene.mob) && scene.mob.direct == emerald && scene.mob.attacker == scene.stand
						&& scene.mob.getHealth() < before, "Emerald lost its identity or its owner was refused");
				helper.assertTrue(!scene.mob.enemyAfterwards, AFTERWARDS);
				scene.hidden(helper);
				var stop = new IllegalStateException("Interrupted emerald");
				scene.mob.duringHit = () -> { throw stop; };
				try {
					emerald.hit(scene.mob);
					helper.fail("Expected interrupted emerald");
				}
				catch (IllegalStateException e) {
					if (e != stop) throw e;
				}
				scene.hidden(helper);
			}
			finally { emerald.discard(); }
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void starFingerKeepsItsHurtCooldown(GameTestHelper helper) {
		try (var scene = new Scene(helper)) {
			var finger = new SPStarFingerEntity(scene.stand, scene.level) {
				boolean hit() { return hurtTarget(scene.mob, getOwner()); }
			};
			try {
				float before = scene.mob.getHealth();
				helper.assertTrue(finger.hit() && scene.mob.direct == finger && scene.mob.getHealth() < before,
						"Star Finger failed the attacker's enemy check");
				helper.assertTrue(!finger.hit(), "Star Finger ignored its existing cooldown");
				scene.hidden(helper);
			}
			finally { finger.discard(); }
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void redBindChecksItsOwnerWithoutDealingDamage(GameTestHelper helper) {
		try (var scene = new Scene(helper, ModStands.MAGICIANS_RED.get())) {
			var bind = new MRRedBindEntity(scene.stand, scene.level) {
				boolean hit() { return hurtTarget(scene.mob, getOwner()); }
			};
			try {
				float before = scene.mob.getHealth();
				helper.assertTrue(bind.hit() && bind.isAttachedTo(scene.mob) && scene.mob.getHealth() == before,
						"The immunity check lost Red Bind's owner or dealt damage");
				scene.hidden(helper);
			}
			finally { bind.discard(); }
		}
		helper.succeed();
	}

	private static void strike(GameTestHelper helper, String name) {
		try (var scene = new Scene(helper)) {
			scene.hidden(helper);
			var power = PowerClass.STAND.attachGet(scene.user);
			var slot = LivingComponentAction.getComponent(scene.stand);
			var ability = (EntityActionType) power.getAbility(name);
			float before = scene.mob.getHealth();
			slot.setAction(ability.initActionOnAbilityUse(scene.level, scene.user, scene.stand, null), scene.user, SyncType.NO_SYNC);
			try {
				for (int i = 0; i < 12 && scene.mob.attacker == null; i++) {
					scene.stand.tickCount++;
					slot.tick();
					power.tick();
				}
				helper.assertTrue(scene.mob.attacker == scene.stand, "No Stand contact for " + name);
				helper.assertTrue(scene.mob.visible && scene.mob.enemy && scene.mob.getHealth() < before,
						"The creature refused the " + name + " because it could not see the attacker as an enemy");
				helper.assertTrue(!scene.mob.enemyAfterwards, AFTERWARDS);
				scene.hidden(helper);
			}
			finally {
				slot.setAction(null, scene.user, SyncType.NO_SYNC);
			}
		}
		helper.succeed();
	}

	/** Vanilla's brain mobs answer a hit in their own hurt, past the hand-over in setLastHurtByMob. */
	@GameTest(template = "empty", batch = BATCH)
	public static void struckBrainMobsGoForTheUser(GameTestHelper helper) {
		try (var scene = new Scene(helper)) {
			scene.mob.discard();
			// Piglins leave a player in gold alone unless they are angry at this very player.
			scene.user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
			var struck = placed(scene, EntityType.PIGLIN, 0, 3);
			var neighbour = placed(scene, EntityType.PIGLIN, 1, 2);
			try {
				var group = List.of(struck, neighbour);
				for (var piglin : group) piglin.getBrain().setMemory(MemoryModuleType.ANGRY_AT, scene.user.getUUID());
				live(struck, neighbour);
				helper.assertTrue(group.stream().allMatch(piglin -> piglin.getTarget() == scene.user),
						"Fixture: the angry piglins are not after the user");
				struck.getBrain().setMemory(MemoryModuleType.NEARBY_ADULT_PIGLINS, List.of(neighbour));
				punch(helper, scene, struck);
				live(struck, neighbour);
				helper.assertTrue(group.stream().allMatch(piglin -> piglin.getTarget() == scene.user
						&& piglin.getBrain().getMemory(MemoryModuleType.ANGRY_AT).orElseThrow().equals(scene.user.getUUID())),
						"One Stand punch made the angry piglins forget the user");
			}
			finally {
				struck.discard();
				neighbour.discard();
			}
			for (EntityType<? extends Mob> type : List.of(EntityType.PIGLIN, EntityType.PIGLIN_BRUTE, EntityType.HOGLIN,
					EntityType.ZOGLIN, EntityType.WARDEN)) {
				var calm = placed(scene, type, 0, 3);
				try {
					if (type == EntityType.WARDEN) {
						// It would dig itself in at once.
						calm.getBrain().setMemory(MemoryModuleType.DIG_COOLDOWN, Unit.INSTANCE);
					}
					punch(helper, scene, calm);
					live(calm);
					helper.assertTrue(calm.getTarget() == scene.user, type + " went for " + calm.getTarget());
				}
				finally { calm.discard(); }
			}
		}
		helper.succeed();
	}

	private static <M extends Mob> M placed(Scene scene, EntityType<M> type, double x, double z) {
		M mob = type.create(scene.level);
		mob.setNoGravity(true);
		mob.setPos(scene.user.position().add(x, 0, z));
		scene.level.addFreshEntity(mob);
		return mob;
	}

	private static void punch(GameTestHelper helper, Scene scene, LivingEntity target) {
		float before = target.getHealth();
		helper.assertTrue(EntityActionInstance.standEntityAttack(scene.stand, target, scene.source, 1)
				&& target.getHealth() < before, "The punch did not land on " + target);
	}

	private static void live(Mob... mobs) {
		for (int tick = 0; tick < 5; tick++) {
			for (var mob : mobs) mob.tick();
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void hiddenUsersStayHidden(GameTestHelper helper) {
		try (var scene = new Scene(helper)) {
			scene.user.setInvisible(true);
			refused(helper, scene, false);
			scene.user.setInvisible(false);
			scene.user.spectator = true;
			refused(helper, scene, false);
			scene.user.spectator = false;
			scene.user.getAbilities().invulnerable = true;
			refused(helper, scene, true);
		}
		helper.succeed();
	}

	private static void refused(GameTestHelper helper, Scene scene, boolean visible) {
		scene.mob.attacker = null;
		float before = scene.mob.getHealth();
		helper.assertTrue(!scene.stand.hurtWithStandAttack(scene.mob, scene.source, 2)
				&& scene.mob.attacker == scene.stand && scene.mob.visible == visible
				&& !scene.mob.enemy && scene.mob.getHealth() == before, "Wrong user visibility or enemy status");
		scene.hidden(helper);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void piercingHitRespectsHiddenAttacker(GameTestHelper helper) {
		try (var scene = new Scene(helper)) {
			var source = new DamageSource(scene.source.typeHolder(), scene.stand) {
				@Override public boolean is(TagKey<DamageType> tag) {
					return tag == DefencePiercing.DAMAGE_CAPS || super.is(tag);
				}
			};
			scene.mob.setTarget(scene.user);
			helper.assertTrue(scene.mob.getTarget() == scene.user, "The mob is not fighting");
			float before = scene.mob.getHealth();
			scene.user.setInvisible(true);
			helper.assertTrue(!LimitBreakingHits.hurt(scene.mob, source, 2) && scene.mob.getHealth() == before,
					"Retried a hit refused because the attacker was hidden");
			scene.user.setInvisible(false);
			helper.assertTrue(LimitBreakingHits.hurt(scene.mob, source, 2) && scene.mob.visible && scene.mob.enemy,
					"The piercing path did not expose the visible user");
			scene.hidden(helper);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void onlyTheAttackingStandBorrowsSight(GameTestHelper helper) {
		try (var first = new Scene(helper); var second = new Scene(helper)) {
			first.mob.duringHit = () -> {
				second.hidden(helper);
				second.mob.duringHit = () -> first.hidden(helper);
				helper.assertTrue(second.stand.hurtWithStandAttack(second.mob, second.source, 1), "Nested hit refused");
				helper.assertTrue(first.stand.canBeSeenAsEnemy(), "Nested hit lost outer attacker");
			};
			helper.assertTrue(first.stand.hurtWithStandAttack(first.mob, first.source, 1), "Outer hit refused");
			var interrupted = new IllegalStateException("interrupted");
			first.mob.duringHit = () -> { throw interrupted; };
			try {
				DamageUtil.hurtThroughInvulTicks(first.mob, first.source, 1);
				helper.fail("Missing test exception");
			}
			catch (IllegalStateException failure) {
				if (failure != interrupted) throw failure;
			}
			first.hidden(helper);
			second.hidden(helper);
		}
		helper.succeed();
	}
}
