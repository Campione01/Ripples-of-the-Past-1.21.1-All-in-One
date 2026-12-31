package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.hamon.UndeadHamonBurn;
import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.api.hamon.UndeadHamonBurn.Weight;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.impl.powers.hamon.EntityHamonChargeState;
import rotp.core.impl.powers.hamon.HamonBlastExplosion;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.pillarman.abilities.PillarmanSelfDetonationAbility.PillarmanExplosion;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class BodyScaleExplosionGameTests {
	private BodyScaleExplosionGameTests() {}

	@GameTest(template = "empty")
	public static void chargedHamonBlastUsesMomentumWhileOrdinaryHamonKeepsTraining(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.trainHamon();
			Player user = scene.user;
			resize(user, 0.75F);
			Vec3 center = user.position();
			Pig normal = scene.target(center.add(1.5, 0, 0));
			Pig small = scene.target(center.add(-1.5, 0, 0));
			resize(small, 0.5F);
			EntityHamonChargeState charge = EntityHamonChargeState.get(user);
			charge.setHamonCharge(1.0F, 200, null, 0.0F);
			Explosion original = new Explosion(helper.getLevel(), user, center.x, center.y, center.z,
					1.5F, false, Explosion.BlockInteraction.KEEP);
			helper.assertTrue(HamonBlastExplosion.chargedExploderBlast(original), "The charged exploder did not blast");
			charge.clear();

			// Impact 0.5 at radius 1.5 gives 8.875 before the pig's 20% Hamon response.
			float config = HamonAbilityHelpers.configHamonDamageMultiplier();
			float damage = 8.875F * 0.2F * config;
			scene.near(normal.getMaxHealth() - normal.getHealth(), damage, "Charge inherits neither training nor user size");
			scene.near(small.getMaxHealth() - small.getHealth(), damage * 0.5F, "Half-size target takes half the blast");
			scene.checkHamonHit(normal, true);
			scene.checkHamonHit(small, true);
			helper.assertTrue(normal.getLastDamageSource() != small.getLastDamageSource(), "Blast hits shared one source");

			resize(user, 1.0F);
			float before = small.getHealth();
			helper.assertTrue(HamonAbilityHelpers.hamonHurt(small, user, 5.0F), "Ordinary Hamon was refused");
			scene.checkHamonHit(small, false);
			scene.near(before - small.getHealth(), 5.0F * 0.2F * config * 2.0F * 2.0F,
					"Ordinary Hamon keeps double training damage and double incoming damage");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void vampireBlastScalesReachAndDamageOnce(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.trainHamon();
			scene.power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			var data = PlayerPower.getPowerData(scene.user, ModPlayerPowers.VAMPIRISM).orElseThrow();
			helper.assertTrue(data.getHamonStrengthLevel() == 10, "Converted vampire needs blast strength 10 x 0.1");
			resize(scene.user, 0.5F);
			Pig hit = scene.detonate("the vampire's burst", () -> scene.burstByOwnHamon(), scene.user.getBoundingBox().getCenter(),
					HamonBlastExplosion.class, 6.0F, 32.5F, 0.2F * HamonAbilityHelpers.configHamonDamageMultiplier());
			scene.checkHamonHit(hit, true);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void pillarManBlastScalesReachAndDamageOnce(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			var data = PlayerPower.getPowerData(scene.user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			data.setEvolutionStage(2, scene.user);
			data.setMode(PillarmanMode.HEAT, scene.user);
			data.setEnergy(scene.user, 300.0F);
			resize(scene.user, 0.5F);
			List<Float> selfHits = new ArrayList<>();
			Consumer<LivingIncomingDamageEvent> record = event -> {
				if (event.getEntity() == scene.user && event.getSource().is(DamageTypeTags.IS_EXPLOSION)
						&& !event.getSource().is(ModDamageTypes.PILLAR_MAN_SELF_DETONATION)) {
					selfHits.add(event.getOriginalAmount());
				}
			};
			Pig hit;
			NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, record);
			try {
				hit = scene.detonate("pillarman_self_detonation", () -> scene.perform("pillarman_self_detonation"), scene.user.position(),
						PillarmanExplosion.class, 3.0F, 16.75F, 1.0F);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(record);
			}
			helper.assertTrue(selfHits.equals(List.of(40.0F)), "Separate explosion self-hit changed to " + selfHits);
			DamageSource source = hit.getLastDamageSource();
			helper.assertTrue(source != null && source.is(ModDamageTypes.PILLAR_MAN_SELF_DETONATION)
					&& source.is(DamageTypeTags.IS_EXPLOSION) && source.getEntity() == scene.user,
					"Pillar Man blast lost its tagged explosion source");
		}
		helper.succeed();
	}

	private static void resize(LivingEntity entity, float scale) {
		entity.getAttribute(Attributes.SCALE).setBaseValue(scale);
		entity.refreshDimensions();
		EntityBodyScaleApplier.tickLiving(entity);
		entity.setHealth(entity.getMaxHealth());
	}

	private static final class Scene implements AutoCloseable {
		private final GameTestHelper helper;
		private final Player user;
		private final PlayerPower power;
		private final List<Pig> targets = new ArrayList<>();

		private Scene(GameTestHelper helper) {
			this.helper = helper;
			BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			ChunkPos chunk = new ChunkPos(origin);
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			user.moveTo(chunk.getMiddleBlockX(), origin.getY() + 48, chunk.getMiddleBlockZ(), 0, 0);
			user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
			power = PowerClass.PLAYER_POWER.attachGet(user);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the power user");
		}

		private void trainHamon() {
			power.setPowerType(ModPlayerPowers.HAMON.get());
			var hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			hamon.setHamonStatPoints(HamonData.HamonStat.STRENGTH, HamonData.pointsAtLevel(10), true, true);
			near(hamon.getHamonDamageMultiplier(), 2.0F, "Training control");
		}

		private Pig target(Vec3 feet) {
			Pig pig = EntityType.PIG.create(helper.getLevel());
			pig.moveTo(feet.x, feet.y, feet.z, 0, 0);
			pig.setNoAi(true);
			pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
			pig.setHealth(pig.getMaxHealth());
			targets.add(pig);
			helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Could not add a blast target");
			return pig;
		}

		private void checkHamonHit(Pig pig, boolean blast) {
			DamageSource source = pig.getLastDamageSource();
			helper.assertTrue(source != null && source.is(ModDamageTypes.HAMON) && !source.is(DamageTypeTags.IS_EXPLOSION)
					&& source.getEntity() == user && source.getDirectEntity() == user
					&& HamonBlastExplosion.isMomentumDamage(source) == blast, "Incorrect Hamon source for blast=" + blast);
		}

		private void perform(String name) {
			var ability = power.getAbility(name);
			helper.assertTrue(ability instanceof EntityActionAbility, "Missing registered ability " + name);
			var action = ((EntityActionAbility) ability).initActionOnAbilityUse(helper.getLevel(), user, user, null);
			action.setPhaseStart(ActionPhase.PERFORM);
			LivingComponentAction actions = LivingComponentAction.getComponent(user);
			actions.setAction(action, user, SyncType.NO_SYNC);
			user.tickCount++;
			actions.tick();
		}

		// a vampire at his last health uses Hamon: it bursts him, and the wave goes out with the flash
		private void burstByOwnHamon() {
			user.setHealth(1.0F);
			helper.assertTrue(UndeadHamonBurn.move(user, Weight.HEAVY, Limb.BODY), "The vampire's own Hamon did not burn him");
			SunburstState state = SunburstState.get(user);
			helper.assertTrue(state.isLocked(), "The vampire's own Hamon did not burst him: " + state.course());
			for (int i = 0; i < SunburstState.WAVE_TICK; i++) {
				state.tick();
			}
		}

		private Pig detonate(String name, Runnable cause, Vec3 center, Class<? extends CustomExplosion> expectedType,
				float baseRadius, float baseDamageAtHalfImpact, float resistance) {
			float radius = baseRadius * (float) Math.pow(0.5, 0.75);
			// Entity reach is twice the radius. The second pig is inside the old reach but beyond the scaled reach.
			Pig hit = target(center.add(radius, 0, 0));
			Pig missed = target(center.add(2 * radius + 0.25, 0, 0));
			List<CustomExplosion> blasts = new ArrayList<>();
			Consumer<ExplosionEvent.Detonate> record = event -> {
				if (event.getExplosion() instanceof CustomExplosion blast && blast.getDirectSourceEntity() == user) {
					blasts.add(blast);
					event.getAffectedBlocks().clear(); // Keep this server fixture free of fire and block changes.
				}
			};
			NeoForge.EVENT_BUS.addListener(ExplosionEvent.Detonate.class, record);
			try {
				cause.run();
			}
			finally {
				NeoForge.EVENT_BUS.unregister(record);
			}
			helper.assertTrue(blasts.size() == 1 && expectedType.isInstance(blasts.getFirst()), name + " did not blast once");
			CustomExplosion blast = blasts.getFirst();
			helper.assertFalse(HamonBlastExplosion.isMomentumDamage(blast.damageSource), "Marked the explosion before a hit");
			near(blast.radius(), radius, name + " effect radius");
			near(blast.getEntityDamageAmount(hit, 0.5), baseDamageAtHalfImpact * 0.5F, name + " fixed impact damage");
			near(hit.getMaxHealth() - hit.getHealth(), baseDamageAtHalfImpact * 0.5F * resistance, name + " falloff damage");
			helper.assertTrue(missed.getHealth() == missed.getMaxHealth() && missed.getLastDamageSource() == null,
					name + " reached outside its scaled diameter");
			return hit;
		}

		private void near(float actual, float expected, String what) {
			helper.assertTrue(Math.abs(actual - expected) < 0.0001F, what + " expected " + expected + ", got " + actual);
		}

		@Override
		public void close() {
			try {
				LivingComponentAction.getComponent(user).setAction(null, SyncType.NO_SYNC);
			}
			finally {
				targets.forEach(Entity::discard);
				user.discard();
			}
		}
	}
}
