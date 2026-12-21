package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHitVisibilityGameTests {
	private static final String BATCH = "stand_hit_visibility";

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
		boolean visible;
		boolean enemy;
		Runnable duringHit;

		Witness(ServerLevel level) {
			super(EntityType.COW, level);
			setNoAi(true);
		}

		@Override public boolean hurt(DamageSource source, float amount) {
			if (!(source.getEntity() instanceof StandEntity stand)) return false;
			attacker = stand;
			visible = stand.canBeSeenByAnyone();
			enemy = canAttack(stand);
			if (duringHit != null) duringHit.run();
			return visible && enemy && super.hurt(source, amount);
		}
	}

	private static final class Scene implements AutoCloseable {
		final User user;
		final StandEntity stand;
		final ServerLevel level;
		final Witness mob;
		final DamageSource source;

		Scene(GameTestHelper helper) {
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
				var type = ModStands.STAR_PLATINUM.get();
				helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "No Star Platinum");
				power.setResolveLevel(4);
				helper.assertTrue(type.summon(user, power), "Cannot summon Star Platinum");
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

		void hidden(GameTestHelper helper) {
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
				scene.hidden(helper);
			}
			finally {
				slot.setAction(null, scene.user, SyncType.NO_SYNC);
			}
		}
		helper.succeed();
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
