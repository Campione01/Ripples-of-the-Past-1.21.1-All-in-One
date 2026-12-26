package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;
import rotp.core.event.ModEventHooks;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.impl.stands.crazydiamond.CrazyDEyeOfEnderInsideEntity;
import rotp.core.impl.stands.crazydiamond.DriedBloodDropsEffect;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GELifeshotState;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.magiciansred.MRDetectorEntity;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.impl.stands.silverchariot.SilverChariotState;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypeTags;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.ArmoredStandStats;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * StandNullificationEvent (R773, the core behind Gold Experience Requiem's Disabler): one test per generic answer of the
 * core, the order of the phases, and the caster's exemption. Each test nullifies a 2-block box around its own cell, so the
 * cells of its batch stay apart; what is "out of range" floats 8 blocks above. The time stop tests run in the time stop
 * batch over chunks far from every cell.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandNullificationGameTests {
	private static final String BATCH = "jojo_ripples_stand_nullification";
	private static final ResourceLocation SOURCE = JojoMod.resLoc("stand_nullification_gametest");
	private static final Vec3 CENTRE = new Vec3(1.5D, 2.0D, 1.5D);
	private static final double RADIUS = 2.0D;
	private static final double OUT_OF_RANGE_Y = 8.0D;
	private static final String TEST_HOLD = "jojo_ripples_test_hold";
	// a nullification here ends every stop of another user over these chunks: no other test may put one there
	private static final ChunkPos STOP_AREA = new ChunkPos(52700, 52700);
	private static final ChunkPos ORDER_AREA = new ChunkPos(52750, 52750);
	private static final PowerSkillUnlocks.Owner TEST_UNLOCKS =
			PowerSkillUnlocks.register(JojoMod.resLoc("stand_nullification_gametest"));

	private StandNullificationGameTests() {}

	/*
	 * G-PROJ: another user's Stand projectile in range is discarded after the others phase; his projectile above the
	 * range, the caster's, an owner-less one and a non-Stand power's (the exempt tag) stay.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void anotherUsersStandProjectileInRangeIsDiscardedAfterTheOthersPhase(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			helper.assertTrue(BuiltInRegistries.ENTITY_TYPE.getTag(ModEntityTypeTags.NULLIFICATION_EXEMPT).isPresent()
					&& ModEntityTypes.TOMMY_GUN_BULLET.get().is(ModEntityTypeTags.NULLIFICATION_EXEMPT)
					&& !ModEntityTypes.SC_RAPIER.get().is(ModEntityTypeTags.NULLIFICATION_EXEMPT),
					"Data tag jojo_ripples:nullification_exempt is not loaded as written");
			Player caster = scene.standUser(new Vec3(0.5D, 2.0D, 0.5D), "star_platinum");
			Player other = scene.standUser(new Vec3(2.5D, 2.0D, 0.5D), "silver_chariot");
			SCRapierEntity othersRapier = scene.place(new SCRapierEntity(other, scene.level), new Vec3(1.5D, 2.5D, 1.5D));
			SCRapierEntity othersAbove = scene.place(new SCRapierEntity(other, scene.level), new Vec3(1.5D, OUT_OF_RANGE_Y, 1.5D));
			SCRapierEntity castersRapier = scene.place(new SCRapierEntity(caster, scene.level), new Vec3(0.5D, 2.5D, 2.5D));
			SCRapierEntity ownerless = scene.place(new SCRapierEntity(ModEntityTypes.SC_RAPIER.get(), scene.level),
					new Vec3(2.5D, 2.5D, 2.5D));
			TommyGunBulletEntity gunBullet = scene.place(new TommyGunBulletEntity(other, scene.level), new Vec3(1.5D, 3.0D, 0.5D));
			boolean[] aliveInOthersPhase = new boolean[1];
			scene.listen(StandNullificationEvent.Others.class, EventPriority.NORMAL, event -> {
				if (event.getCaster() == caster) {
					aliveInOthersPhase[0] = !othersRapier.isRemoved();
				}
			});

			scene.nullify(caster);

			helper.assertTrue(aliveInOthersPhase[0], "The core discarded a projectile before the add-ons' others phase");
			helper.assertTrue(othersRapier.isRemoved(), "Another user's Silver Chariot rapier in range was not discarded");
			helper.assertTrue(!othersAbove.isRemoved() && !castersRapier.isRemoved() && !ownerless.isRemoved()
							&& !gunBullet.isRemoved(),
					"Discarded what stays: above the range=" + othersAbove.isRemoved() + " the caster's="
							+ castersRapier.isRemoved() + " owner-less=" + ownerless.isRemoved() + " Tommy gun bullet="
							+ gunBullet.isRemoved());
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	/*
	 * G-EFFECT: another user's Stand effect whose target is in range ends at once, through its own stop() (a Gold
	 * Experience lifeform still tied to its creator turns back); one whose target is above the range, the caster's own
	 * and one that says it is a finished result (endsOnNullification false) stay.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void anotherUsersStandEffectOnATargetInRangeEndsThroughItsStop(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.standUser(new Vec3(0.5D, 2.0D, 0.5D), "star_platinum");
			Player other = scene.standUser(new Vec3(2.5D, 2.0D, 0.5D), "crazy_diamond");
			Pig marked = scene.pig(new Vec3(1.5D, 2.0D, 1.5D));
			Pig markedAbove = scene.pig(new Vec3(1.5D, OUT_OF_RANGE_Y, 1.5D));
			Pig markedByCaster = scene.pig(new Vec3(0.5D, 2.0D, 2.5D));
			Pig kept = scene.pig(new Vec3(2.5D, 2.0D, 2.5D));
			Pig lifeform = scene.pig(new Vec3(1.5D, 2.0D, 2.5D));
			StandPower othersPower = StandPower.get(other);
			StandPower castersPower = StandPower.get(caster);
			StandEffectInstance blood = scene.bloodDrops(othersPower, marked);
			StandEffectInstance bloodAbove = scene.bloodDrops(othersPower, markedAbove);
			StandEffectInstance castersBlood = scene.bloodDrops(castersPower, markedByCaster);
			StandEffectInstance finished = new DriedBloodDropsEffect(ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get()) {
				@Override
				public boolean endsOnNullification() {
					return false;
				}
			}.withTarget(kept);
			othersPower.userStandEffects.addEffect(finished);
			GECreatedLifeformEffect tied = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
			tied.withTarget(lifeform);
			othersPower.userStandEffects.addEffect(tied);
			helper.assertTrue(tied.endsOnNullification() && tied.countsTowardLimit(scene.level.getGameTime()),
					"NULLIFY premise: a lifeform made this tick is not tied to its creator");

			scene.nullify(caster);

			helper.assertTrue(!othersPower.userStandEffects.getEffects().contains(blood) && blood.isStopped(),
					"Another user's blood drops on a pig in range did not end at once");
			helper.assertTrue(!othersPower.userStandEffects.getEffects().contains(tied) && lifeform.isRemoved(),
					"Another user's tied lifeform in range did not turn back: effect left="
							+ othersPower.userStandEffects.getEffects().contains(tied) + " pig removed=" + lifeform.isRemoved());
			helper.assertTrue(othersPower.userStandEffects.getEffects().contains(bloodAbove) && !bloodAbove.isStopped()
							&& castersPower.userStandEffects.getEffects().contains(castersBlood)
							&& othersPower.userStandEffects.getEffects().contains(finished) && !finished.isStopped(),
					"Ended what stays: target above the range=" + !othersPower.userStandEffects.getEffects().contains(bloodAbove)
							+ " the caster's=" + !castersPower.userStandEffects.getEffects().contains(castersBlood)
							+ " a finished result=" + !othersPower.userStandEffects.getEffects().contains(finished));
			helper.succeed();
		}
		finally {
			scene.level.getEntitiesOfClass(GETransformationEntity.class, scene.cell()).forEach(Entity::discard);
			scene.close();
		}
	}

	/*
	 * G-COMPONENT: another Stand user's possession, puppet control and grab of creatures in range are let go; a
	 * possession above the range, a player sealed in an Angelo Rock (owner decision 2), a Pillar Man's hiding and a hold
	 * by someone with no Stand (Q8) stay.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void anotherUsersPossessionControlAndGrabInRangeAreLetGo(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.standUser(new Vec3(0.5D, 2.0D, 0.5D), "star_platinum");
			Player possessor = scene.standUser(new Vec3(1.5D, 2.0D, 0.5D), "magicians_red");
			Player controller = scene.standUser(new Vec3(2.5D, 2.0D, 0.5D), "hierophant_green");
			Player grabber = scene.standUser(new Vec3(0.5D, 2.0D, 1.5D), "silver_chariot");
			Player farPossessor = scene.standUser(new Vec3(2.5D, 2.0D, 1.5D), "the_world");
			Player sealed = scene.standUser(new Vec3(0.5D, 2.0D, 2.5D), "crazy_diamond");
			Player hider = scene.standUser(new Vec3(1.5D, 2.0D, 2.5D), "gold_experience");
			Player noStand = scene.player(new Vec3(2.5D, 2.0D, 2.5D));
			Pig possessed = scene.pig(new Vec3(1.5D, 2.0D, 1.5D));
			Pig controlled = scene.pig(new Vec3(2.0D, 2.0D, 1.0D));
			Pig grabbed = scene.pig(new Vec3(1.0D, 2.0D, 2.0D));
			Pig possessedAbove = scene.pig(new Vec3(2.5D, OUT_OF_RANGE_Y, 1.5D));
			Pig hidingPlace = scene.pig(new Vec3(1.0D, 2.0D, 1.0D));
			Pig heldByNoStand = scene.pig(new Vec3(2.0D, 2.0D, 2.0D));
			AngeloRockEntity rock = scene.place(new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), scene.level),
					new Vec3(0.5D, 2.0D, 2.5D));
			LivingComponentPossession.setPossessionTarget(possessor, possessed, TEST_HOLD);
			LivingComponentPossession.setPossessionTarget(farPossessor, possessedAbove, TEST_HOLD);
			LivingComponentPossession.setPossessionTarget(sealed, rock, "angelo_rock");
			LivingComponentPossession.setPossessionTarget(hider, hidingPlace, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			LivingComponentPossession.setPossessionTarget(noStand, heldByNoStand, TEST_HOLD);
			EntityComponentController.setControlTarget(controller, controlled, "mob");
			grabber.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(grabbed);
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(possessor) == possessed
							&& EntityComponentController.getControlTarget(controller) == controlled
							&& LivingComponentGrab.getEntityGrabbedBy(grabber) == grabbed,
					"NULLIFY premise: the holds were not set");

			scene.nullify(caster);

			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(possessor) == null,
					"Another user's possession of a pig in range was not let go");
			helper.assertTrue(EntityComponentController.getControlTarget(controller) == null
							&& EntityComponentController.getCurrentController(controlled) == null,
					"Another user's puppet control of a pig in range was not let go");
			helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(grabber) == null
							&& LivingComponentGrab.getEntityGrabbing(grabbed) == null,
					"Another user's grab of a pig in range was not let go");
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(farPossessor) == possessedAbove
							&& LivingComponentPossession.getEntityPossessedBy(sealed) == rock
							&& LivingComponentPossession.getEntityPossessedBy(hider) == hidingPlace
							&& LivingComponentPossession.getEntityPossessedBy(noStand) == heldByNoStand,
					"Let go of what stays: above the range=" + (LivingComponentPossession.getEntityPossessedBy(farPossessor) == null)
							+ " Angelo Rock=" + (LivingComponentPossession.getEntityPossessedBy(sealed) == null)
							+ " Pillar Man=" + (LivingComponentPossession.getEntityPossessedBy(hider) == null)
							+ " no Stand=" + (LivingComponentPossession.getEntityPossessedBy(noStand) == null));
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void onlyStandHarmReleasesOneSealedPlayerAlive(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			var user = scene.place(new AngeloRockPossessionGameTests.RecordingPlayer(scene.level, "RockZero"), CENTRE);
			Vec3 besideUser = new Vec3(2.5D, 2.0D, 2.5D);
			var other = scene.place(new AngeloRockPossessionGameTests.RecordingPlayer(scene.level, "RockBeside"), besideUser);
			user.setGameMode(GameType.SURVIVAL);
			other.setGameMode(GameType.SURVIVAL);
			var power = PowerClass.STAND.attachGet(user);
			power.setStand(JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("gold_experience")));
			var stand = power.getStandInstance().orElseThrow();
			var rock = scene.place(new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), scene.level), CENTRE);
			var beside = scene.place(new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), scene.level), besideUser);
			LivingComponentPossession.setPossessionTarget(user, rock, LivingComponentPossession.ANGELO_ROCK);
			LivingComponentPossession.setPossessionTarget(other, beside, LivingComponentPossession.ANGELO_ROCK);
			StandNullificationEvent.postStandTarget(other, user, SOURCE);
			helper.assertTrue(user.isSpectator() && LivingComponentPossession.getEntityPossessedBy(user) == rock,
					"Ordinary target nullification opened the rock");
			StandNullificationEvent.postStandHarm(user, user, SOURCE);
			helper.assertTrue(user.isAlive() && user.hurtSources.isEmpty() && !user.noPhysics
							&& user.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
							&& !LivingComponentPossession.isHeldByPossession(user)
							&& StandPower.get(user).getStandInstance().orElseThrow() == stand,
					"Undoing the seal did not return the living player and Stand");
			helper.assertTrue(other.isSpectator() && LivingComponentPossession.getEntityPossessedBy(other) == beside,
					"Releasing one player opened the other rock");
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	/*
	 * Status effects (owner decisions 1 and 3): a player in range loses every effect, a hostile creature its beneficial
	 * ones; the caster's, a passive creature's and a player's above the range stay. A creature an answer let go of high in
	 * the air lands under the Slow Falling the core gives after the clear.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void playersInRangeLoseEveryEffectAndHostileCreaturesTheirBuffs(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.standUser(new Vec3(0.5D, 2.0D, 0.5D), "star_platinum");
			Player player = scene.player(new Vec3(2.5D, 2.0D, 0.5D));
			Player playerAbove = scene.player(new Vec3(2.5D, OUT_OF_RANGE_Y, 0.5D));
			Player letGoHigh = scene.player(new Vec3(0.5D, OUT_OF_RANGE_Y, 2.5D));
			Zombie zombie = scene.mob(EntityType.ZOMBIE, new Vec3(1.5D, 2.0D, 1.5D));
			Pig pig = scene.pig(new Vec3(1.5D, 2.0D, 2.5D));
			for (LivingEntity living : List.<LivingEntity>of(caster, player, playerAbove, zombie, pig)) {
				living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400, 0));
				living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 400, 0));
				living.addEffect(new MobEffectInstance(MobEffects.GLOWING, 400, 0));
			}
			letGoHigh.fallDistance = 6.0F;
			Player layered = scene.player(new Vec3(1.5D, 2.0D, 0.5D));
			StandStatusOrigins.apply(layered, new MobEffectInstance(MobEffects.WEAKNESS, 400, 0), caster);
			layered.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1));
			helper.assertTrue(layered.getEffect(MobEffects.WEAKNESS).getAmplifier() == 1, "Missing stronger layer");
			scene.listen(StandNullificationEvent.Others.class, EventPriority.NORMAL, event -> {
				if (event.getCaster() == caster) {
					event.protectLanding(letGoHigh);
				}
			});

			scene.nullify(caster);

			helper.assertTrue(letGoHigh.hasEffect(MobEffects.SLOW_FALLING) && letGoHigh.fallDistance == 0.0F,
					"A creature an answer let go of in the air did not get its landing: slow falling="
							+ letGoHigh.hasEffect(MobEffects.SLOW_FALLING) + " fall=" + letGoHigh.fallDistance);

			helper.assertTrue(player.getActiveEffects().isEmpty(),
					"A player in range kept effects: " + player.getActiveEffects());
			helper.assertTrue(layered.hasEffect(MobEffects.WEAKNESS)
							&& layered.getEffect(MobEffects.WEAKNESS).getAmplifier() == 0,
					"The protected Stand's effect alone should remain: " + layered.getActiveEffects());
			helper.assertTrue(!zombie.hasEffect(MobEffects.MOVEMENT_SPEED) && zombie.hasEffect(MobEffects.WEAKNESS)
							&& zombie.hasEffect(MobEffects.GLOWING),
					"A zombie in range must lose its buff only: " + zombie.getActiveEffects());
			helper.assertTrue(caster.getActiveEffects().size() == 3 && pig.getActiveEffects().size() == 3
							&& playerAbove.getActiveEffects().size() == 3,
					"Cleared what stays: the caster's=" + caster.getActiveEffects() + " a pig's=" + pig.getActiveEffects()
							+ " a player's above the range=" + playerAbove.getActiveEffects());
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	/*
	 * The core's own Stands' rows: another user's Sensory Overload ends (the caster's own Life Shot stays), Crazy
	 * Diamond's misshaping is cured, a creature riding Crazy Diamond's eye of ender is let out unhurt, and another user's
	 * Magician's Red detector goes.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void theCoreStandsRowsReturnToZero(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.standUser(new Vec3(0.5D, 2.0D, 0.5D), "gold_experience");
			Player other = scene.standUser(new Vec3(2.5D, 2.0D, 0.5D), "magicians_red");
			Pig shot = scene.pig(new Vec3(1.5D, 2.0D, 1.5D));
			Pig shotByCaster = scene.pig(new Vec3(0.5D, 2.0D, 2.5D));
			Pig misshapen = scene.pig(new Vec3(2.5D, 2.0D, 2.5D));
			Pig rider = scene.pig(new Vec3(1.5D, 2.0D, 2.5D));
			shot.setNoAi(false);
			shotByCaster.setNoAi(false);
			GELifeshotState.get(shot).setShooter(other.getUUID());
			GELifeshotState.get(shotByCaster).setShooter(caster.getUUID());
			shot.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 400, 0));
			shotByCaster.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 400, 0));
			misshapen.addEffect(new MobEffectInstance(ModStatusEffects.MISSHAPEN_LEGS, 400, 0));
			CrazyDEyeOfEnderInsideEntity eye = new CrazyDEyeOfEnderInsideEntity(scene.level, rider);
			scene.add(eye);
			MRDetectorEntity detector = scene.place(new MRDetectorEntity(other, scene.level), new Vec3(2.5D, 3.0D, 1.5D));
			helper.assertTrue(shot.hasEffect(ModStatusEffects.SENSORY_OVERLOAD) && shot.isNoAi()
							&& shotByCaster.hasEffect(ModStatusEffects.SENSORY_OVERLOAD) && rider.getVehicle() == eye,
					"NULLIFY premise: the Life Shots or the eye of ender ride were not set");

			scene.nullify(caster);

			helper.assertTrue(!shot.hasEffect(ModStatusEffects.SENSORY_OVERLOAD) && !shot.isNoAi(),
					"Another user's Sensory Overload on a pig in range did not end, or left it without AI");
			helper.assertTrue(shotByCaster.hasEffect(ModStatusEffects.SENSORY_OVERLOAD),
					"The caster's own Life Shot on a pig in range was ended");
			helper.assertTrue(!misshapen.hasEffect(ModStatusEffects.MISSHAPEN_LEGS), "A misshapen pig in range was not cured");
			helper.assertTrue(eye.isRemoved() && rider.getVehicle() == null && rider.isAlive()
							&& rider.getHealth() == rider.getMaxHealth(),
					"The pig inside Crazy Diamond's eye of ender was not let out unhurt: eye removed=" + eye.isRemoved()
							+ " vehicle=" + rider.getVehicle() + " health=" + rider.getHealth());
			helper.assertTrue(detector.isRemoved(), "Another user's Magician's Red detector in range stayed");
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	/*
	 * Silver Chariot (R773, by the G1 rules): another user's Chariot in range puts its armor back on and gets its launched
	 * rapier back, as a fresh summon has both; a Chariot above the range keeps its armor off.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void anotherUsersSilverChariotPutsItsArmorBackOnAndGetsItsRapierBack(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.standUser(new Vec3(0.5D, 2.0D, 0.5D), "star_platinum");
			Player chariot = scene.chariotUser(new Vec3(1.5D, 2.0D, 1.5D));
			Player chariotAbove = scene.chariotUser(new Vec3(1.5D, OUT_OF_RANGE_Y, 1.5D));
			StandEntity stand = StandPower.get(chariot).getSummonedStandEntity();
			StandEntity standAbove = StandPower.get(chariotAbove).getSummonedStandEntity();
			SilverChariotState state = SilverChariotState.get(chariot);
			SilverChariotState stateAbove = SilverChariotState.get(chariotAbove);
			scene.takeArmorOff(chariot, stand);
			scene.takeArmorOff(chariotAbove, standAbove);
			SCRapierEntity rapier = scene.place(new SCRapierEntity(stand, scene.level), new Vec3(2.5D, 3.0D, 2.5D));
			state.setHasRapier(false);
			stand.refreshSilverChariotStateAfterMutation(chariot);
			AABB range = new AABB(helper.absoluteVec(CENTRE), helper.absoluteVec(CENTRE)).inflate(RADIUS);
			helper.assertTrue(!stand.isSilverChariotArmorVisible() && !stand.isSilverChariotRapierVisible()
							&& stand.getBoundingBox().intersects(range) && !standAbove.getBoundingBox().intersects(range),
					"NULLIFY premise: the Chariots' armor and rapier were not taken off, or a Stand stood on the wrong side"
							+ " of the range: in range=" + stand.getBoundingBox().intersects(range) + " above="
							+ standAbove.getBoundingBox().intersects(range));

			scene.nullify(caster);

			helper.assertTrue(state.hasArmor() && state.ticksAfterArmorRemoval() == 0 && state.armoredStats() == null
							&& stand.isSilverChariotArmorVisible(),
					"Another user's Silver Chariot in range did not put its armor back on: armor=" + state.hasArmor()
							+ " shown=" + stand.isSilverChariotArmorVisible() + " ticks=" + state.ticksAfterArmorRemoval());
			helper.assertTrue(rapier.isRemoved() && state.hasRapier() && stand.isSilverChariotRapierVisible(),
					"Another user's launched rapier in range did not come back to its Chariot: removed=" + rapier.isRemoved()
							+ " rapier=" + state.hasRapier() + " shown=" + stand.isSilverChariotRapierVisible());
			helper.assertTrue(!stateAbove.hasArmor() && !standAbove.isSilverChariotArmorVisible(),
					"A Silver Chariot above the range put its armor back on");
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	/*
	 * The caster's own power is never touched (owner, 2026-11-08): his projectile, Stand effect, possession, puppet
	 * control, grab, detector, Life Shot and status effects stay, while another user's projectile next to them goes.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void theCastersOwnPowerStaysWhileAnotherUsersGoes(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.standUser(new Vec3(0.5D, 2.0D, 0.5D), "gold_experience");
			Player other = scene.standUser(new Vec3(2.5D, 2.0D, 0.5D), "silver_chariot");
			Pig marked = scene.pig(new Vec3(0.5D, 2.0D, 2.5D));
			Pig possessed = scene.pig(new Vec3(1.5D, 2.0D, 1.5D));
			Pig controlled = scene.pig(new Vec3(2.5D, 2.0D, 2.5D));
			Pig grabbed = scene.pig(new Vec3(1.5D, 2.0D, 2.5D));
			Pig shot = scene.pig(new Vec3(2.5D, 2.0D, 1.5D));
			SCRapierEntity othersRapier = scene.place(new SCRapierEntity(other, scene.level), new Vec3(1.5D, 3.0D, 0.5D));
			SCRapierEntity castersRapier = scene.place(new SCRapierEntity(caster, scene.level), new Vec3(0.5D, 3.0D, 1.5D));
			MRDetectorEntity detector = scene.place(new MRDetectorEntity(caster, scene.level), new Vec3(1.0D, 3.0D, 1.0D));
			StandPower power = StandPower.get(caster);
			StandEffectInstance blood = scene.bloodDrops(power, marked);
			shot.setNoAi(false);
			GELifeshotState.get(shot).setShooter(caster.getUUID());
			shot.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 400, 0));
			caster.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400, 0));
			caster.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 400, 0));
			caster.addEffect(new MobEffectInstance(ModStatusEffects.MISSHAPEN_ARMS, 400, 0));
			EntityComponentController.setControlTarget(caster, controlled, "mob");
			caster.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(grabbed);
			LivingComponentPossession.setPossessionTarget(caster, possessed, TEST_HOLD);

			scene.nullify(caster);

			helper.assertTrue(othersRapier.isRemoved(), "NULLIFY premise: another user's rapier next to the caster's stayed");
			helper.assertTrue(!castersRapier.isRemoved() && !detector.isRemoved()
							&& power.userStandEffects.getEffects().contains(blood) && !blood.isStopped()
							&& shot.hasEffect(ModStatusEffects.SENSORY_OVERLOAD),
					"The caster's own entity or effect ended: rapier=" + castersRapier.isRemoved() + " detector="
							+ detector.isRemoved() + " blood drops=" + !power.userStandEffects.getEffects().contains(blood)
							+ " Life Shot=" + !shot.hasEffect(ModStatusEffects.SENSORY_OVERLOAD));
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(caster) == possessed
							&& EntityComponentController.getControlTarget(caster) == controlled
							&& LivingComponentGrab.getEntityGrabbedBy(caster) == grabbed,
					"The caster's own possession, control or grab was let go");
			helper.assertTrue(caster.hasEffect(MobEffects.MOVEMENT_SPEED) && caster.hasEffect(MobEffects.WEAKNESS)
							&& caster.hasEffect(ModStatusEffects.MISSHAPEN_ARMS),
					"The caster's own status effects were cleared: " + caster.getActiveEffects());
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	/*
	 * Owner Q5: another user's time stop in range ends as interrupted, with its cooldown and without the early-end refund
	 * that a plain interruption of the same stop gives; the caster's own stop goes on. Every stop and the range are far
	 * from the test cells.
	 */
	@GameTest(template = "empty", timeoutTicks = 60, batch = GameTestBatches.TIME_STOP)
	public static void anotherUsersTimeStopEndsInterruptedWithItsCooldownAndNoRefund(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.timeStopUser(new Vec3(0.5D, 2.0D, 0.5D));
			Player stopper = scene.timeStopUser(new Vec3(1.5D, 2.0D, 0.5D));
			Player plain = scene.timeStopUser(new Vec3(2.5D, 2.0D, 0.5D));
			StandPower stopperPower = StandPower.get(stopper);
			StandPower plainPower = StandPower.get(plain);
			stopperPower.setStamina(stopperPower.getMaxStamina() / 2.0F);
			plainPower.setStamina(plainPower.getMaxStamina() / 2.0F);
			scene.startStop(caster, STOP_AREA);
			scene.startStop(stopper, STOP_AREA);
			scene.startStop(plain, STOP_AREA);
			List<TimeStopLifecycleEvent.Removed> removed = new ArrayList<>();
			Consumer<TimeStopLifecycleEvent.Removed> onRemoved = event -> {
				if (event.getInstance().userId() == stopper.getId()) {
					removed.add(event);
				}
			};
			scene.listeners.add(onRemoved);
			NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, TimeStopLifecycleEvent.Removed.class, onRemoved);
			helper.runAfterDelay(5, () -> {
				try {
					TimeStopState state = scene.timeStops();
					helper.assertTrue(state.getInstance(stopper.getId()).map(instance -> instance.ticksPassed() > 0).orElse(false)
									&& state.getInstance(plain.getId()).isPresent() && state.getInstance(caster.getId()).isPresent(),
							"NULLIFY premise: a stop did not run its ticks: the one to cut=" + state.getInstance(stopper.getId())
									+ " the plain one=" + state.getInstance(plain.getId()).isPresent() + " the caster's="
									+ state.getInstance(caster.getId()).isPresent());
					helper.assertTrue(!stopperPower.isAbilityOnCooldown(TimeStopLearning.TIME_STOP),
							"NULLIFY premise: the stop to cut already has its cooldown");
					float plainBefore = plainPower.getStamina();
					state.removeInstance(plain.getId(), TimeStopLifecycleEvent.RemovalReason.INTERRUPTED);
					float plainRefund = plainPower.getStamina() - plainBefore;
					float stopperBefore = stopperPower.getStamina();

					StandNullificationEvent.post(caster, scene.farCentre(STOP_AREA), 8.0D, SOURCE);

					helper.assertTrue(plainRefund > 1.0F,
							"NULLIFY premise: a plain interruption gave no refund to withhold: " + plainRefund);
					helper.assertTrue(state.getInstance(stopper.getId()).isEmpty() && removed.size() == 1
									&& removed.get(0).getReason() == TimeStopLifecycleEvent.RemovalReason.INTERRUPTED
									&& !removed.get(0).getInstance().refundUnusedStartCost(),
							"Another user's stop did not end as interrupted without its refund: left="
									+ state.getInstance(stopper.getId()) + " removed=" + removed.size());
					helper.assertTrue(stopperPower.getStamina() == stopperBefore,
							"The cut stop gave stamina back: " + stopperBefore + " -> " + stopperPower.getStamina()
									+ " (a plain interruption gave " + plainRefund + ")");
					helper.assertTrue(stopperPower.isAbilityOnCooldown(TimeStopLearning.TIME_STOP),
							"The cut stop's cooldown did not come");
					helper.assertTrue(state.getInstance(caster.getId()).isPresent(), "The caster's own stop was cut");
				}
				finally {
					scene.close();
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | Error error) {
			scene.close();
			throw error;
		}
	}

	/*
	 * The order: the core's time stops end before the time phase, the time phase is answered before the others, an
	 * answer that throws stops neither the phase after it nor the core's answers, and the caster's stop goes on.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = GameTestBatches.TIME_STOP)
	public static void timeAnswersRunFirstAndABrokenAnswerStopsNothingAfterIt(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player caster = scene.timeStopUser(new Vec3(0.5D, 2.0D, 0.5D));
			GameTestTimeStops.Held held = GameTestTimeStops.hold(helper, ORDER_AREA, 1, 100);
			scene.startStop(caster, ORDER_AREA);
			List<String> order = new ArrayList<>();
			scene.listen(StandNullificationEvent.Time.class, EventPriority.NORMAL, event -> {
				if (event.getCaster() == caster) {
					order.add("time held=" + held.isActive() + " caster's=" + scene.timeStops().getInstance(caster.getId()).isPresent());
				}
			});
			scene.listen(StandNullificationEvent.Time.class, EventPriority.LOWEST, event -> {
				if (event.getCaster() == caster) {
					throw new IllegalStateException("Deliberate throw of StandNullificationGameTests: the later answers must still run");
				}
			});
			scene.listen(StandNullificationEvent.Others.class, EventPriority.NORMAL, event -> {
				if (event.getCaster() == caster) {
					order.add("others");
				}
			});

			StandNullificationEvent.post(caster, scene.farCentre(ORDER_AREA), 8.0D, SOURCE);

			helper.assertTrue(order.equals(List.of("time held=false caster's=true", "others")),
					"The phases ran out of order, or before the core's time stops ended: " + order);
			helper.assertTrue(!held.isActive() && scene.timeStops().getInstance(caster.getId()).isPresent(),
					"After the nullification: held stop active=" + held.isActive() + " the caster's stop="
							+ scene.timeStops().getInstance(caster.getId()).isPresent());
			helper.succeed();
		}
		finally {
			scene.close();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "_distant_stop")
	public static void harmOnlyLeavesTheTargetInADistantStop(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			Player target = scene.player(CENTRE);
			Player stopper = scene.timeStopUser(CENTRE.add(1, 0, 0));
			ChunkPos distant = new ChunkPos(target.chunkPosition().x + 5, target.chunkPosition().z);
			new GameTestChunkTickets(helper).holdChunk(distant);
			stopper.setPos(distant.getMiddleBlockX() + 0.5, target.getY(), distant.getMiddleBlockZ() + 0.5);
			scene.startStop(stopper, target.chunkPosition());
			TimeStopState state = scene.timeStops();
			helper.assertTrue(stopper.chunkPosition().getChessboardDistance(target.chunkPosition()) > 4
					&& state.shouldFreeze(target), "the distant user's stop must cover the target");
			StandNullificationEvent.postStandHarm(target, target, SOURCE);
			helper.assertTrue(state.getInstance(stopper.getId()).isPresent() && state.shouldFreeze(target),
					"the harm post released the target from a continuing stop");
			StandNullificationEvent.postStandTarget(target, target, SOURCE);
			helper.assertTrue(state.getInstance(stopper.getId()).isPresent() && !state.shouldFreeze(target),
					"ordinary target nullification must still release just that body");
		}
		finally {
			scene.close();
		}
		helper.succeed();
	}

	private static final class Scene {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final List<Entity> entities = new ArrayList<>();
		private final List<Object> listeners = new ArrayList<>();
		private final List<Integer> stops = new ArrayList<>();
		private final List<Player> summoned = new ArrayList<>();
		private boolean closed;

		private Scene(GameTestHelper helper) {
			this.helper = helper;
			this.level = helper.getLevel();
		}

		private Player player(Vec3 relative) {
			Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			player.setNoGravity(true);
			Vec3 pos = helper.absoluteVec(relative);
			player.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
			helper.assertTrue(level.addFreshEntity(player), "NULLIFY premise: could not add a player");
			entities.add(player);
			return player;
		}

		private Player standUser(Vec3 relative, String standId) {
			Player player = player(relative);
			StandType standType = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(standId));
			StandPower power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(standType != null && StandPowerTransitions.insert(power, new StandInstance(standType)).status()
					== StandPowerTransitions.Status.APPLIED, "NULLIFY premise: could not give " + standId);
			return player;
		}

		// a stop lives through the lifecycle's ticks only while its starter stays unlocked, its Resolve level included
		private Player timeStopUser(Vec3 relative) {
			Player player = standUser(relative, "the_world");
			StandPower power = StandPower.get(player);
			PowerSkillUnlocks.Result unlocked = TEST_UNLOCKS.forceUnlock(power, TimeStopLearning.TIME_STOP);
			power.setResolveLevel(power.getMaxResolveLevel());
			Ability timeStop = power.getMoveset().getAbility(TimeStopLearning.TIME_STOP);
			helper.assertTrue((unlocked == PowerSkillUnlocks.Result.UNLOCKED || unlocked == PowerSkillUnlocks.Result.ALREADY_UNLOCKED)
							&& timeStop != null && timeStop.isAbilityUnlocked(power),
					"NULLIFY premise: could not unlock the time stop: " + unlocked);
			return player;
		}

		// a fake server player, as the Silver Chariot equipment tests summon it
		private Player chariotUser(Vec3 relative) {
			Player user = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "NullifiedChariot"));
			user.getAbilities().instabuild = false;
			Vec3 pos = helper.absoluteVec(relative);
			user.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
			helper.assertTrue(level.addFreshEntity(user), "NULLIFY premise: could not add a Silver Chariot user");
			summoned.add(user);
			StandType standType = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("silver_chariot"));
			StandPower power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(standType != null && StandPowerTransitions.insert(power, new StandInstance(standType)).status()
							== StandPowerTransitions.Status.APPLIED && standType.summon(user, power)
							&& power.getSummonedStandEntity() != null,
					"NULLIFY premise: could not summon Silver Chariot");
			return user;
		}

		private void takeArmorOff(Player user, StandEntity stand) {
			SilverChariotState state = SilverChariotState.get(user);
			state.setHasArmor(false);
			state.incrementTicksAfterArmorRemoval();
			state.setArmoredStats(new ArmoredStandStats(StandPower.get(user).getPowerType().getStandStats(), 0.0D, false));
			stand.refreshSilverChariotStateAfterMutation(user);
		}

		private Pig pig(Vec3 relative) {
			return mob(EntityType.PIG, relative);
		}

		private <T extends Mob> T mob(EntityType<T> type, Vec3 relative) {
			T mob = helper.spawn(type, relative);
			mob.setNoAi(true);
			mob.setNoGravity(true);
			mob.setPersistenceRequired();
			entities.add(mob);
			return mob;
		}

		private <T extends Entity> T place(T entity, Vec3 relative) {
			Vec3 pos = helper.absoluteVec(relative);
			entity.setPos(pos.x, pos.y, pos.z);
			entity.setDeltaMovement(Vec3.ZERO);
			entity.setNoGravity(true);
			return add(entity);
		}

		private <T extends Entity> T add(T entity) {
			helper.assertTrue(level.addFreshEntity(entity), "NULLIFY premise: could not add " + entity);
			entities.add(entity);
			return entity;
		}

		private StandEffectInstance bloodDrops(StandPower power, LivingEntity target) {
			StandEffectInstance effect = ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get().create(level).withTarget(target);
			power.userStandEffects.addEffect(effect);
			return effect;
		}

		// moved far from every test cell, with the start's charge an early end would refund a share of
		private void startStop(Player user, ChunkPos area) {
			StandPower power = StandPower.get(user);
			Ability timeStop = power.getMoveset().getAbility(TimeStopLearning.TIME_STOP);
			TimeStopState.Instance instance = TimeStopState.Instance.of(user.getId(), 100, 100, area, 1, user,
					"jojo_ripples_stand_nullification_test").withArea(area, 1);
			helper.assertTrue(timeStop != null && timeStops().commitPreStart(
					ModEventHooks.onTimeStopPreStart(level, instance), timeStop, 100.0F, 10.0F),
					"NULLIFY premise: the time stop of " + user + " was not committed");
			stops.add(user.getId());
		}

		private TimeStopState timeStops() {
			return level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		}

		private Vec3 farCentre(ChunkPos area) {
			return new Vec3(area.getMiddleBlockX() + 0.5D, 64.0D, area.getMiddleBlockZ() + 0.5D);
		}

		private AABB cell() {
			return new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6.0D, 12.0D, 6.0D);
		}

		private <T extends StandNullificationEvent> void listen(Class<T> phase, EventPriority priority, Consumer<T> listener) {
			listeners.add(listener);
			NeoForge.EVENT_BUS.addListener(priority, false, phase, listener);
		}

		private void nullify(Player caster) {
			StandNullificationEvent.post(caster, helper.absoluteVec(CENTRE), RADIUS, SOURCE);
		}

		private void close() {
			if (closed) {
				return;
			}
			closed = true;
			try {
				for (int id : stops) {
					if (timeStops().getInstance(id).isPresent()) {
						timeStops().removeInstance(id);
					}
				}
			}
			finally {
				for (Object listener : listeners) {
					NeoForge.EVENT_BUS.unregister(listener);
				}
				for (Player user : summoned) {
					GameTestPlayers.discardAfterFailedSetup(user);
				}
				for (Entity entity : entities) {
					entity.discard();
				}
			}
		}
	}
}
