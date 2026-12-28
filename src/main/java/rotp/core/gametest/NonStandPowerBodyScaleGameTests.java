package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.SpaceRipperStingyEyesEntity;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.entity.HamonBlockChargeEntity;
import rotp.core.impl.powers.hamon.entity.HamonProjectileShieldEntity;
import rotp.core.impl.powers.hamon.entity.HamonSendoOverdriveEntity;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanDivineSandstormEntity;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.s2c.TrHamonParticlesPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;

@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class NonStandPowerBodyScaleGameTests {
	private static final String BATCH = "non_stand_power_body_scale";
	private static final double HALF_SIZE_REACH = Math.pow(0.5, 0.75);

	// reach: areas and melee reach; strength: flat damage
	private record Size(double body, double reach, double strength) {}

	private static final Size HALF = new Size(0.5, 0.59460356, 0.5);
	private static final Size NATURAL = new Size(1, 1, 1);
	private static final Size DOUBLE = new Size(2, 1.6817928, 1.8528482);

	private NonStandPowerBodyScaleGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void overdriveScalesReachAndHamonDamageOnce(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			HamonData hamon = scene.hamon();
			EntityActionAbility overdrive = scene.ability("hamon_overdrive");
			Cow far = scene.cow(scene.user.position().add(0, 0, 6.2));
			scene.actions.entityAim.setTarget(new ActionTarget(far));
			helper.assertTrue(overdrive.checkSpecificConditions(scene.power).isPositive(), "Full-size Overdrive missed");
			scene.resize(0.5);
			helper.assertFalse(overdrive.checkSpecificConditions(scene.power).isPositive(), "Shrunk Overdrive kept full reach");

			// Just inside the scaled range, beyond the vanilla punch that accompanies Overdrive.
			Cow near = scene.cow(scene.user.position().add(0, 0, 5));
			scene.actions.entityAim.setTarget(new ActionTarget(near));
			helper.assertTrue(overdrive.checkSpecificConditions(scene.power).isPositive()
					&& !scene.user.canInteractWithEntity(near, 1.0), "Could not isolate the scaled Hamon hit");
			float efficiency = hamon.getActionEfficiency(600, true, ModHamonSkills.OVERDRIVE.get(), scene.user);
			float fullDamage = HamonAbilityHelpers.hamonDamageAmount(near, 2 * efficiency)
					* hamon.getHamonDamageMultiplier() * HamonAbilityHelpers.configHamonDamageMultiplier();
			helper.assertTrue(fullDamage > 0, "No Hamon damage at full size");
			float before = near.getHealth();
			HamonAbilityHelpers.takeLastSparkEmitter();
			scene.perform("hamon_overdrive", 1);
			var sparks = HamonAbilityHelpers.takeLastSparkEmitter();
			scene.near(before - near.getHealth(), fullDamage * 0.5, "Overdrive damage");
			helper.assertTrue(sparks != null && sparks.entityId() == near.getId(), "Overdrive sent no sparks to its target");
			var handler = new TrHamonParticlesPacket.Handler(JojoMod.resLoc("trhamonparticles"));
			var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
			try {
				handler.encode(sparks, buffer);
				var decoded = handler.decode(buffer);
				helper.assertTrue(decoded.equals(sparks) && !buffer.isReadable(), "Overdrive spark packet changed in transit");
				scene.near(decoded.fxScale(), 0.5, "Overdrive spark scale");
			}
			finally {
				buffer.release();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void sendoWaveScalesRadiusAndThickness(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			HamonData hamon = scene.hamon();
			hamon.learnSkill(ModHamonSkills.SENDO_OVERDRIVE.get());
			scene.resize(0.5);
			BlockPos wall = scene.user.blockPosition().south(2);
			var original = scene.level.getBlockState(wall);
			helper.assertTrue(original.isAir(), "Sendo target cell is occupied");
			try {
				scene.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
				scene.actions.entityAim.setTarget(new ActionTarget(wall, Direction.NORTH));
				float efficiency = hamon.getActionEfficiency(900, false, ModHamonSkills.SENDO_OVERDRIVE.get(), scene.user);
				double radius = (2 + 3.0 * hamon.getHamonControlLevel() / HamonData.MAX_STAT_LEVEL) * efficiency;
				scene.perform("sendo_overdrive", 1);
				var wave = scene.spawned(HamonSendoOverdriveEntity.class, e -> wall.equals(e.getTargetedBlockPos()), 1).getFirst();
				wave.tick();
				scene.near(wave.radius, radius * HALF_SIZE_REACH, "Sendo wave radius");
				scene.near(wave.getBoundingBox().getXsize(), 2 * radius * HALF_SIZE_REACH, "Sendo wave diameter");
				scene.near(wave.getBoundingBox().getZsize(), 1 + HALF_SIZE_REACH, "Sendo wave thickness");
			}
			finally {
				scene.level.setBlockAndUpdate(wall, original);
			}
		}
		helper.succeed();
	}

	// Who stands on the aimed floor or beside the aimed wall is outside the block: the wave has to come out of it.
	@GameTest(template = "empty", batch = BATCH)
	public static void sendoWaveComesOutOfTheAimedBlockAtEverySize(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (Size size : List.of(new Size(0.2, 0.3, 0.2), HALF, NATURAL, DOUBLE)) {
			for (Direction face : List.of(Direction.UP, Direction.NORTH)) {
				try (Scene scene = new Scene(helper)) {
					scene.hamon().learnSkill(ModHamonSkills.SENDO_OVERDRIVE.get());
					scene.resize(size.body());
					BlockPos block = scene.user.blockPosition().south(2);
					scene.put(block, Blocks.STONE.defaultBlockState());
					Vec3 beside = face == Direction.UP
							? Vec3.atBottomCenterOf(block.above()).add(0, 0, 0.7)
							: Vec3.atBottomCenterOf(block).add(0, 0, -0.95);
					Cow target = scene.cow(beside);
					scene.actions.entityAim.setTarget(new ActionTarget(block, face));
					scene.perform("sendo_overdrive", 1);
					var wave = scene.spawned(HamonSendoOverdriveEntity.class, e -> block.equals(e.getTargetedBlockPos()), 1)
							.getFirst();
					for (int i = 0; i < 15; i++) {
						wave.tick();
					}
					String where = "size " + size.body() + ", face " + face;
					double thickness = face == Direction.UP
							? wave.getBoundingBox().getYsize() : wave.getBoundingBox().getZsize();
					if (Math.abs(thickness - 1 - size.reach()) > 1.0E-4) {
						wrong.add(where + ": thickness " + thickness + ", not " + (1 + size.reach()));
					}
					if (target.getHealth() >= target.getMaxHealth()) {
						wrong.add(where + ": the wave missed who stands at the block");
					}
				}
			}
		}
		helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
		helper.succeed();
	}

	// The user is back at the natural size when the cactus bursts, and the charge has been saved and loaded meanwhile.
	@GameTest(template = "empty", batch = BATCH)
	public static void chargedCactusBurstsByTheSizeOfWhoChargedIt(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (Size size : List.of(HALF, NATURAL, DOUBLE)) {
			burst(helper, size, null, wrong);
		}
		burst(helper, DOUBLE, older -> {
			older.remove("MoveScale");
			older.remove("StatScale");
		}, wrong);
		burst(helper, DOUBLE, unusable -> {
			unusable.putFloat("MoveScale", 0);
			unusable.putFloat("StatScale", Float.NaN);
		}, wrong);
		helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
		helper.succeed();
	}

	// spoiled: takes the size out of the save, which then counts as the natural one; null leaves the save as it is
	private static void burst(GameTestHelper helper, Size size, Consumer<CompoundTag> spoiled, List<String> wrong) {
		Size counts = spoiled != null ? NATURAL : size;
		try (Scene scene = new Scene(helper)) {
			scene.hamon().learnSkill(ModHamonSkills.PLANT_BLOCK_INFUSION.get());
			scene.resize(size.body());
			BlockPos pot = scene.user.blockPosition().south(2);
			scene.put(pot, Blocks.POTTED_CACTUS.defaultBlockState());
			scene.actions.entityAim.setTarget(new ActionTarget(pot, Direction.NORTH));
			scene.perform("plant_infusion", 1);
			var charge = scene.spawned(HamonBlockChargeEntity.class, e -> pot.equals(e.blockPosition()), 1).getFirst();
			scene.resize(1);
			scene.user.setPos(scene.user.position().add(0, -20, 0));
			CompoundTag saved = charge.saveWithoutId(new CompoundTag());
			charge.discard();
			if (spoiled != null) {
				spoiled.accept(saved);
			}
			HamonBlockChargeEntity loaded = ModEntityTypes.HAMON_BLOCK_CHARGE.get().create(scene.level);
			loaded.load(saved);
			Vec3 center = Vec3.atCenterOf(pot);
			double[] distances = { 0.5 + 2 * counts.reach(), 0.5 + 4 * counts.reach() - 0.05, 0.5 + 4 * counts.reach() + 0.05 };
			List<Cow> targets = new ArrayList<>();
			for (double distance : distances) {
				targets.add(scene.cow(center.add(0, distance, 0)));
			}
			for (int i = 0; i < 60; i++) {
				loaded.tick();
			}
			helper.assertTrue(scene.level.getBlockState(pot).isAir(), "The charged cactus did not burst");
			for (int i = 0; i < distances.length; i++) {
				double shares = distances[i] / counts.reach();
				double expected = i == 2 ? 0 : 0.2 * (48 - shares * shares) * counts.strength();
				double taken = targets.get(i).getMaxHealth() - targets.get(i).getHealth();
				if (Math.abs(taken - expected) > 1.0E-3) {
					wrong.add("size " + size.body() + (spoiled != null ? " without its size in the save" : "") + " at " + distances[i]
							+ " blocks: damage " + taken + ", not " + expected);
				}
			}
			RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
			try {
				loaded.writeSpawnData(buffer);
				HamonBlockChargeEntity seen = ModEntityTypes.HAMON_BLOCK_CHARGE.get().create(scene.level);
				seen.readSpawnData(buffer);
				helper.assertFalse(buffer.isReadable(), "The spawn data of the charge was not read to its end");
				float drawn = seen.saveWithoutId(new CompoundTag()).getFloat("MoveScale");
				if (Math.abs(drawn - counts.reach()) > 1.0E-4) {
					wrong.add("size " + size.body() + ": a client draws the burst at size " + drawn + ", not " + counts.reach());
				}
			}
			finally {
				buffer.release();
			}
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void bloodGiftCostsASmallVampireItsShareOfTheHealth(GameTestHelper helper) {
		for (Size size : List.of(HALF, NATURAL, DOUBLE)) {
			try (Scene scene = new Scene(helper)) {
				Player receiver = scene.giftReceiver(size);
				receiver.setPos(scene.user.position().add(0, 0, 1));
				float price = (float) (10 * Math.min(1, size.strength()));
				scene.user.setHealth(price);
				helper.assertFalse(scene.ability("vampirism_blood_gift").checkSpecificConditions(scene.power).isPositive(),
						"Size " + size.body() + " may give the last " + price + " health");
				scene.user.setHealth(price + 0.5F);
				helper.assertTrue(scene.ability("vampirism_blood_gift").checkSpecificConditions(scene.power).isPositive(),
						"Size " + size.body() + " may not give with " + scene.user.getHealth() + " health");
				scene.perform("vampirism_blood_gift", 1);
				helper.assertTrue(PlayerPower.get(receiver).getPowerType() == ModPlayerPowers.VAMPIRISM.get(),
						"The gift of size " + size.body() + " made no vampire");
				scene.near(scene.user.getHealth(), 0.5, "Health of size " + size.body() + " after the gift");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void targetsOfTheUsersOwnPowersReachByTheUsersSize(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (Size size : List.of(HALF, NATURAL, DOUBLE)) {
			try (Scene scene = new Scene(helper)) {
				Player receiver = scene.giftReceiver(size);
				scene.user.setHealth(scene.user.getMaxHealth());
				scene.endsAt("vampirism_blood_gift", receiver, size, wrong);
			}
			try (Scene scene = new Scene(helper)) {
				scene.vampire();
				scene.resize(size.body());
				Cow prey = scene.cow(scene.user.position().add(0, 0, 1));
				scene.endsAt("vampirism_blood_drain", prey, size, wrong);
				scene.endsAt("vampirism_freeze", prey, size, () -> {
					prey.setHealth(prey.getMaxHealth());
					prey.invulnerableTime = 0;
					scene.perform("vampirism_freeze", 1);
					return prey.getHealth() < prey.getMaxHealth();
				}, wrong);
			}
			try (Scene scene = new Scene(helper)) {
				scene.power.setPowerType(ModPlayerPowers.ZOMBIE.get());
				scene.resize(size.body());
				scene.endsAt("zombie_devour", scene.cow(scene.user.position().add(0, 0, 1)), size, wrong);
			}
			try (Scene scene = new Scene(helper)) {
				scene.pillarMan(PillarmanMode.NONE);
				scene.resize(size.body());
				scene.endsAt("pillarman_absorption", scene.cow(scene.user.position().add(0, 0, 1)), size, wrong);
			}
			try (Scene scene = new Scene(helper)) {
				HamonData hamon = scene.hamon();
				hamon.learnSkill(ModHamonSkills.OVERDRIVE.get());
				hamon.learnSkill(ModHamonSkills.HYPNOSIS.get());
				scene.resize(size.body());
				Wolf wolf = EntityType.WOLF.create(scene.level);
				wolf.setNoAi(true);
				wolf.setNoGravity(true);
				wolf.setPos(scene.user.position().add(0, 0, 1));
				helper.assertTrue(scene.level.addFreshEntity(wolf), "Could not add the wolf");
				scene.owned.add(wolf);
				scene.aimEndsAt("hamon_overdrive", wolf, size, wrong);
				scene.aimEndsAt("hypnosis", wolf, size, wrong);
			}
		}
		helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
		helper.succeed();
	}

	// the cold takes 4 from a skeleton of a quarter of the size, 1 from a natural one
	@GameTest(template = "empty", batch = BATCH)
	public static void freezeTurnsASmallSkeletonBeforeItKillsIt(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.vampire();
			Skeleton skeleton = EntityType.SKELETON.create(scene.level);
			skeleton.setNoAi(true);
			skeleton.setNoGravity(true);
			skeleton.setPos(scene.user.position().add(0, 0, 1));
			skeleton.getAttribute(Attributes.SCALE).setBaseValue(0.25);
			helper.assertTrue(scene.level.addFreshEntity(skeleton), "Could not add the skeleton");
			scene.owned.add(skeleton);
			skeleton.setHealth(3);
			// on Normal every second skeleton turns
			long seed = 0;
			while (!RandomSource.create(seed).nextBoolean()) seed++;
			skeleton.getRandom().setSeed(seed);
			scene.actions.entityAim.setTarget(new ActionTarget(skeleton));
			scene.perform("vampirism_freeze", 1);
			scene.near(skeleton.getHealth(), 3, "Health of the skeleton as it turned");
			scene.spawned(Stray.class, Entity::isAlive, 1);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void projectileShieldResizesWhileHeld(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.hamon().learnSkill(ModHamonSkills.PROJECTILE_SHIELD.get());
			scene.resize(0.5);
			scene.hold("projectile_shield");
			scene.tick(1);
			var shield = scene.spawned(HamonProjectileShieldEntity.class, e -> e.getOwnerEntity() == scene.user, 1).getFirst();
			scene.near(shield.getShieldWidth(), 8 * HALF_SIZE_REACH, "Shield width");
			scene.near(shield.getShieldHeight(), 4 * HALF_SIZE_REACH, "Shield height");
			scene.near(shield.getZ() - scene.user.getZ(), 2 * HALF_SIZE_REACH, "Shield distance");
			scene.resize(1.5);
			scene.tick(1);
			double grown = Math.pow(1.5, 0.75);
			scene.near(shield.getShieldWidth(), 8 * grown, "Refreshed shield width");
			scene.near(shield.getShieldHeight(), 4 * grown, "Refreshed shield height");
			scene.near(shield.getZ() - scene.user.getZ(), 2 * grown, "Refreshed shield distance");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void breathRestoresTheSameEnergyAfterShrinking(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			HamonData hamon = scene.hamon();
			float gain = hamon.getMaxBreathStability() / hamon.getFullEnergyTicks();
			hamon.setEnergy(0);
			scene.resize(0.25);
			scene.hold("hamon_breath");
			scene.tick(1);
			hamon.tick(scene.power);
			helper.assertTrue(gain > 0, "Breath has no energy to restore");
			scene.near(hamon.getEnergy(), gain, "Breath energy per tick");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void spaceRipperScalesBothEyesAndHitsAtTheExtendedTip(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.vampire();
			scene.resize(4);
			scene.perform("vampirism_space_ripper_stingy_eyes", 1);
			var beams = scene.spawned(SpaceRipperStingyEyesEntity.class, e -> e.getOwner() == scene.user, 2);
			int difficulty = scene.level.getDifficulty().getId();
			double speed = (0.5 + 0.25 * difficulty) * 2;
			double damage = (1 + difficulty) * (2 - 0.4 * Math.exp(-(4 - 1.6) / 0.4));
			scene.near(beams.getFirst().getOriginPoint(1).distanceTo(beams.getLast().getOriginPoint(1)),
					0.1875 * 4, "Eye separation");
			for (var beam : beams) {
				scene.near(beam.getSizeScale(), 2.5, "Capped beam scale");
				scene.near(beam.getBbWidth(), beam.getType().getWidth() * 2.5, "Capped beam width");
				scene.near(beam.getBaseDamage(), damage, "Soft-capped beam damage");
				beam.tick();
				scene.near(beam.getLength(), speed, "First beam extension");
			}
			// Only one beam moves a second time. Its target's near face is just short of the new tip.
			var beam = beams.getFirst();
			Cow target = scene.cow(beam.getOriginPoint(1).add(0, -0.5, 2 * speed - 0.4 + EntityType.COW.getWidth() / 2));
			float before = target.getHealth();
			beam.tick();
			scene.near(before - target.getHealth(), damage, "Damage at the end of the swept beam");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void clawScalesOnlyItsBonusOnTopOfBodyAttack(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.vampire();
			scene.checkMelee("vampirism_claw_lacerate", 6, 4);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void darkAuraScalesRangeButKeepsDuration(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.vampire();
			scene.resize(0.25);
			double radius = (16 * scene.level.getDifficulty().getId() - 8) * 0.5;
			helper.assertTrue(radius > 0, "Dark Aura needs a non-peaceful level");
			Vec3 center = scene.user.getBoundingBox().getCenter();
			Cow inside = scene.cow(center.add(-1, radius - 0.5, 0));
			Cow outside = scene.cow(center.add(1, radius + 0.5, 0));
			scene.perform("vampirism_dark_aura", 1);
			var effect = inside.getEffect(MobEffects.WEAKNESS);
			helper.assertTrue(effect != null && effect.getDuration() == 600, "Missing full Dark Aura effect inside range");
			helper.assertFalse(outside.hasEffect(MobEffects.WEAKNESS), "Dark Aura reached beyond its scaled box");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void zombieSummonKeepsCountSizeAndBloodCost(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.vampire();
			scene.resize(0.25);
			int count = scene.level.getDifficulty().getId();
			helper.assertTrue(count > 0, "Zombie Summon needs a non-peaceful level");
			var blood = VampirismState.get(scene.user).blood();
			float before = blood.current();
			scene.perform("vampirism_zombie_summon", 1);
			var zombies = scene.spawned(HungryZombieEntity.class, e -> e.isEntityOwner(scene.user), count);
			scene.near(before - blood.current(), 100, "Zombie Summon blood cost");
			for (var zombie : zombies) {
				scene.near(zombie.getScale(), 1, "Summoned zombie scale");
				scene.near(zombie.getMaxHealth(), 30, "Summoned zombie health");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void smallSandstormScalesRadiusHitboxAndDamageOnce(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.pillarMan(PillarmanMode.WIND);
			scene.resize(0.5);
			scene.perform("pillarman_small_sandstorm", 1);
			var wave = scene.spawned(PillarmanDivineSandstormEntity.class, e -> e.getOwner() == scene.user, 1).getFirst();
			CompoundTag saved = wave.saveWithoutId(new CompoundTag());
			scene.near(saved.getFloat("Radius"), 1.5 * HALF_SIZE_REACH, "Sandstorm radius");
			scene.near(wave.getBbWidth(), 1.2 * 1.5 * HALF_SIZE_REACH, "Sandstorm collision width");
			scene.near(saved.getFloat("Damage"), 3, "Sandstorm damage");
			helper.assertTrue(wave.ticksLifespan() == 40, "Sandstorm duration changed");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void bladeSlashScalesOnlyItsBonusOnTopOfBodyAttack(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.pillarMan(PillarmanMode.LIGHT);
			scene.checkMelee("pillarman_blade_slash", 9, 5);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void lightFlashScalesBothRangeThresholds(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.pillarMan(PillarmanMode.LIGHT);
			scene.resize(0.25);
			Vec3 feet = scene.user.position();
			Cow close = scene.cow(feet.add(0, 0, 2));
			Cow middle = scene.cow(feet.add(0, 0, 3));
			Cow edge = scene.cow(feet.add(0, 7.5, 0));
			Cow outside = scene.cow(feet.add(0, 9, 0));
			scene.perform("pillarman_light_flash", 1);
			for (Cow target : List.of(close, middle, edge)) {
				var effect = target.getEffect(MobEffects.BLINDNESS);
				helper.assertTrue(effect != null && effect.getDuration() == (target == close ? 200 : 80),
						"Wrong Light Flash duration at distance " + target.distanceTo(scene.user));
			}
			helper.assertFalse(outside.hasEffect(MobEffects.BLINDNESS), "Light Flash reached beyond eight blocks");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void stoneFormRetainsChargeTimeAndFreeToggle(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			PillarmanData data = scene.pillarMan(PillarmanMode.NONE);
			scene.resize(0.25);
			float energy = data.getEnergy();
			EntityActionInstance form = scene.hold("pillarman_stone_form");
			helper.assertTrue(form.getPhase() == ActionPhase.BUTTON_CHARGE && form.getCurPhaseLength() == 40,
					"Stone Form must still charge for forty ticks");
			scene.tick(39);
			helper.assertFalse(data.isStoneFormEnabled(), "Stone Form triggered early");
			scene.tick(2);
			helper.assertTrue(data.isStoneFormEnabled(), "Stone Form failed to activate");
			scene.near(data.getEnergy(), energy, "Stone Form energy");
		}
		helper.succeed();
	}

	// Tick only the registered action and the entities under test, without passive drain, AI or daylight ticks.
	private static final class Scene implements AutoCloseable {
		private static final short KEY = 1;
		final GameTestHelper helper;
		final ServerLevel level;
		final Player user;
		final PlayerPower power;
		final LivingComponentAction actions;
		final List<Entity> owned = new ArrayList<>();
		private final List<BlockPos> blocks = new ArrayList<>();

		Scene(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			ChunkPos chunk = new ChunkPos(origin);
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			user.moveTo(chunk.getMinBlockX() + 8.5, origin.getY() + 40, chunk.getMinBlockZ() + 4.5, 0, 0);
			user.setYHeadRot(0);
			user.setNoGravity(true);
			power = PowerClass.PLAYER_POWER.attachGet(user);
			actions = LivingComponentAction.getComponent(user);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the power user");
		}

		HamonData hamon() {
			power.setPowerType(ModPlayerPowers.HAMON.get());
			HamonData data = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			data.setBreathStability(data.getMaxBreathStability());
			data.setEnergy(data.getMaxEnergy());
			return data;
		}

		void vampire() {
			power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			VampirismData data = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
			data.setVampireFullPower(true, user);
			VampirismState.get(user).blood().setCurrent(100);
			data.setBloodLevel(100);
		}

		PillarmanData pillarMan(PillarmanMode mode) {
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			PillarmanData data = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			data.setEvolutionStage(2, user);
			data.setMode(mode, user);
			data.setEnergy(user, 300);
			return data;
		}

		// a vampire of the size with the blood for a gift, aiming at who can take it
		Player giftReceiver(Size size) {
			vampire();
			VampirismState.get(user).blood().setCurrent(350);
			PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow().setBloodLevel(350);
			resize(size.body());
			Player receiver = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			receiver.setNoGravity(true);
			receiver.setPos(user.position().add(0, 0, 1));
			PowerClass.PLAYER_POWER.attachGet(receiver);
			helper.assertTrue(level.addFreshEntity(receiver), "Could not add the receiver of the gift");
			owned.add(receiver);
			receiver.setHealth(6);
			actions.entityAim.setTarget(new ActionTarget(receiver));
			return receiver;
		}

		void endsAt(String name, Entity target, Size size, List<String> wrong) {
			endsAt(name, target, size, () -> ability(name).checkSpecificConditions(power).isPositive(), wrong);
		}

		// 2 blocks at the natural size, as the power's range measures them
		void endsAt(String name, Entity target, Size size, BooleanSupplier takesIt, List<String> wrong) {
			for (double off : new double[] { -0.05, 0.05 }) {
				double near = 0;
				double far = 10;
				for (int step = 0; step < 40; step++) {
					double middle = (near + far) / 2;
					target.setPos(user.position().add(0, 0, middle));
					if (ActionTargetRange.getDistance(user, target.getBoundingBox()) < 2 * size.reach() + off) {
						near = middle;
					}
					else {
						far = middle;
					}
				}
				aimAt(target);
				if (takesIt.getAsBoolean() != off < 0) {
					wrong.add("size " + size.body() + ": " + name + " " + off + " blocks from the end of its range");
				}
			}
		}

		// for a range of 8 blocks: it is the aim that ends first, at vanilla's 3 for all but a big user
		void aimEndsAt(String name, Entity target, Size size, List<String> wrong) {
			for (double off : new double[] { -0.05, 0.05 }) {
				target.setPos(user.getX(), user.getEyeY() - target.getBbHeight() / 2,
						user.getZ() + 3 * Math.max(1, size.reach()) + off + target.getBbWidth() / 2);
				aimAt(target);
				if (ability(name).checkSpecificConditions(power).isPositive() != off < 0) {
					wrong.add("size " + size.body() + ": " + name + " " + off + " blocks from the end of its aim");
				}
			}
		}

		// what a client sends with its crosshair on the target: vanilla's pick
		void aimAt(Entity target) {
			user.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
			actions.entityAim.setTarget(user.canInteractWithEntity(target, 0) ? new ActionTarget(target) : ActionTarget.EMPTY);
		}

		void resize(double scale) {
			user.getAttribute(Attributes.SCALE).setBaseValue(scale);
			user.refreshDimensions();
			EntityBodyScaleApplier.tickLiving(user);
			near(user.getScale(), scale, "Body size");
		}

		void checkMelee(String name, int ticks, float bonus) {
			var attack = user.getAttribute(Attributes.ATTACK_DAMAGE);
			attack.setBaseValue(4);
			attack.addTransientModifier(new AttributeModifier(JojoMod.resLoc("body_scale_test_attack"),
					2, AttributeModifier.Operation.ADD_VALUE));
			double fullAttack = attack.getValue();
			resize(0.5);
			near(attack.getValue(), fullAttack - 2, name + " scaled base with fixed additive bonus");
			Cow target = cow(user.position().add(0, 0, 1));
			actions.entityAim.setTarget(new ActionTarget(target));
			float before = target.getHealth();
			perform(name, ticks);
			near(before - target.getHealth(), fullAttack - 2 + bonus * 0.5, name + " melee damage");
		}

		Cow cow(Vec3 pos) {
			Cow target = EntityType.COW.create(level);
			target.moveTo(pos.x, pos.y, pos.z, 0, 0);
			target.setNoAi(true);
			target.setNoGravity(true);
			target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(64);
			target.setHealth(target.getMaxHealth());
			helper.assertTrue(level.addFreshEntity(target), "Could not add a target");
			owned.add(target);
			return target;
		}

		void put(BlockPos pos, BlockState state) {
			helper.assertTrue(level.getBlockState(pos).isAir(), "The place of a test block is taken: " + pos);
			level.setBlockAndUpdate(pos, state);
			blocks.add(pos);
		}

		EntityActionAbility ability(String name) {
			var ability = power.getAbility(name);
			helper.assertTrue(ability instanceof EntityActionAbility, "Missing registered ability " + name);
			return (EntityActionAbility) ability;
		}

		void perform(String name, int ticks) {
			var action = ability(name).initActionOnAbilityUse(level, user, user, null);
			action.setPhaseStart(ActionPhase.PERFORM);
			actions.setAction(action, user, SyncType.NO_SYNC);
			tick(ticks);
		}

		EntityActionInstance hold(String name) {
			var action = ability(name).initActionOnAbilityUse(level, user, user, null);
			actions.setAction(action, user, SyncType.NO_SYNC);
			user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.put(KEY,
					new HeldInputEntry(KEY, 1L, PowerClass.PLAYER_POWER, action));
			return action;
		}

		void tick(int count) {
			for (int i = 0; i < count; i++) {
				user.tickCount++;
				actions.tick();
			}
		}

		<T extends Entity> List<T> spawned(Class<T> type, Predicate<T> test, int expected) {
			List<T> entities = level.getEntitiesOfClass(type, user.getBoundingBox().inflate(10), test);
			owned.addAll(entities);
			helper.assertTrue(entities.size() == expected,
					"Expected " + expected + " " + type.getSimpleName() + ", got " + entities.size());
			return entities;
		}

		void near(double actual, double expected, String what) {
			helper.assertTrue(Math.abs(actual - expected) < 0.0001, what + " expected " + expected + ", got " + actual);
		}

		@Override
		public void close() {
			user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.clear();
			actions.setAction(null, SyncType.NO_SYNC);
			owned.forEach(Entity::discard);
			blocks.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
			user.discard();
		}
	}
}
