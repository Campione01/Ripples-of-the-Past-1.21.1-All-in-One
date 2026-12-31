package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import rotp.core.JojoModConfig;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.vampirism.BloodEconomy;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReversiblePlayerPowerGameTests {
	private ReversiblePlayerPowerGameTests() {}

	@GameTest(template = "empty")
	public static void vampireDeathCloneKeepsOnlyFullPowerWhenEnabled(GameTestHelper helper) {
		ModConfigSpec.BooleanValue keep = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "keepVampirismOnDeath"));
		boolean previous = keep.get();
		try {
			keep.set(true);
			assertVampireDeathClone(helper, false, false, false);
			assertVampireDeathClone(helper, true, false, true);
			assertVampireDeathClone(helper, false, true, false);
			assertVampireDeathClone(helper, true, true, true);
			keep.set(false);
			assertVampireDeathClone(helper, true, true, false);
		}
		finally {
			keep.set(previous);
		}
		helper.succeed();
	}

	private static void assertVampireDeathClone(GameTestHelper helper, boolean fullPower, boolean exchanged, boolean retained) {
		GameProfile profile = new GameProfile(UUID.randomUUID(), "VampireClone");
		FakePlayer original = new FakePlayer(helper.getLevel(), profile);
		FakePlayer replacement = new FakePlayer(helper.getLevel(), profile);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(original);
			if (exchanged) {
				PlayerPowerTransitions.exchangeFresh(power, null, ModPlayerPowers.VAMPIRISM.get()).orElseThrow();
			}
			else {
				power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			}
			power.getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow().setVampireFullPower(fullPower, original);

			replacement.getAttributes().assignBaseValues(original.getAttributes());
			NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(replacement, original, true));
			var cloned = PowerClass.PLAYER_POWER.attachGet(replacement).getCurTypeData(ModPlayerPowers.VAMPIRISM);
			helper.assertTrue(retained ? cloned.filter(VampirismData::isVampireAtFullPower).isPresent() : cloned.isEmpty(),
					"Unexpected vampire death clone, fullPower=" + fullPower + ", exchanged=" + exchanged
							+ ", expected retained=" + retained);
		}
		finally {
			original.discard();
			replacement.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void emptyNonStandSlotRoundTrips(GameTestHelper helper) {
		LivingEntity user = helper.spawn(EntityType.VILLAGER, new BlockPos(1, 2, 1));
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		var zombie = ModPlayerPowers.ZOMBIE.get();
		float originalMaxHealth = user.getMaxHealth();
		user.setHealth(7.0F);

		SlotSnapshot empty = PlayerPowerTransitions.snapshotCurrent(power).orElseThrow();
		helper.assertTrue(empty.power().isEmpty() && empty.powerTypeId() == null,
				"An empty slot must be distinguishable from a failed snapshot");
		helper.assertTrue(SlotSnapshot.load(new CompoundTag()).isEmpty(), "A missing archive decoded as an empty slot");
		SlotSnapshot displaced = PlayerPowerTransitions.exchangeFresh(power, null, zombie).orElseThrow();
		helper.assertTrue(displaced.equals(empty), "The first exchange did not return the empty predecessor");
		helper.assertTrue(power.getPowerType() == zombie && user.hasEffect(MobEffects.NIGHT_VISION)
				&& user.getMaxHealth() > originalMaxHealth, "Fresh zombie passives were not installed on the mob");
		helper.assertTrue(user.getHealth() == 7.0F && power.getCurTypeData(ModPlayerPowers.ZOMBIE).orElseThrow().getEnergy() == 0.0F,
				"The exchange granted current health or zombie energy");

		user.setHealth(user.getMaxHealth());
		SlotSnapshot loadedEmpty = SlotSnapshot.load(displaced.save()).orElseThrow();
		SlotSnapshot removed = PlayerPowerTransitions.exchangeArchived(power, zombie.getId(), loadedEmpty).orElseThrow();
		helper.assertTrue(zombie.getId().equals(removed.powerTypeId()) && power.getPowerType() == null,
				"Restoring an empty slot did not return and clear the zombie data");
		helper.assertTrue(!user.hasEffect(MobEffects.NIGHT_VISION) && NativeGifts.level(user, NativeGift.HEALTH) == 0
				&& power.peekTypeDataNbt(zombie.getId()).isEmpty(), "The cleared zombie left passives or attached data");
		helper.assertTrue(user.getMaxHealth() == originalMaxHealth && user.getHealth() == originalMaxHealth,
				"Clearing the health boost must clamp only to the new maximum");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void hamonTrainingSurvivesContinuousExchanges(GameTestHelper helper) {
		Player user = mockPlayer(helper);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		var hamon = ModPlayerPowers.HAMON.get();
		var vampire = ModPlayerPowers.VAMPIRISM.get();
		var pillar = ModPlayerPowers.PILLAR_MAN.get();
		var trainedSkill = ModHamonSkills.ZOOM_PUNCH.get();
		var technique = ModHamonSkills.CHARACTER_ZEPPELI.get();
		double baseAttack = user.getAttributeValue(Attributes.ATTACK_DAMAGE);

		PlayerPowerTransitions.exchangeFresh(power, null, hamon).orElseThrow();
		HamonData data = power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
		data.setHamonStatPoints(HamonStat.STRENGTH, HamonData.pointsAtLevel(41), true, true);
		data.setHamonStatPoints(HamonStat.CONTROL, HamonData.pointsAtLevel(23), true, true);
		data.setBreathingLevel(52.375F);
		data.setEnergy(17.5F);
		helper.assertTrue(data.learnSkill(trainedSkill) && data.pickHamonTechnique(user, technique),
				"Test setup could not learn Zoom Punch and Zeppeli's technique");

		SlotSnapshot hamonArchive = PlayerPowerTransitions.exchangeFresh(power, hamon.getId(), vampire).orElseThrow();
		SlotSnapshot vampArchive = PlayerPowerTransitions.exchangeFresh(power, vampire.getId(), pillar).orElseThrow();
		helper.assertTrue(vampire.getId().equals(vampArchive.powerTypeId()) && power.getPowerType() == pillar,
				"The second exchange did not archive its immediate predecessor");
		helper.assertTrue(power.getCurTypeData(ModPlayerPowers.HAMON).isEmpty()
				&& power.peekTypeDataNbt(hamon.getId()).isEmpty(), "Archived training stayed attached");

		CompoundTag exposed = hamonArchive.power().orElseThrow().powerDataNbt();
		exposed.putFloat("BreathingLevel", 0.0F);
		SlotSnapshot saved = SlotSnapshot.load(hamonArchive.save()).orElseThrow();
		SlotSnapshot pillarArchive = PlayerPowerTransitions.exchangeArchived(power, pillar.getId(), saved).orElseThrow();
		helper.assertTrue(pillar.getId().equals(pillarArchive.powerTypeId()), "Restoring Hamon did not archive Pillar Man");
		HamonData restored = power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
		helper.assertTrue(restored != data && restored.getHamonStrengthLevel() == 41 && restored.getHamonControlLevel() == 23
				&& restored.getBreathingLevel() == 52.375F && restored.getEnergy() == 17.5F,
				"Archived Hamon strength, control, breathing or energy changed");
		helper.assertTrue(restored.isSkillLearned(trainedSkill) && restored.characterIs(technique)
				&& power.isAbilityUnlocked("zoom_punch"), "Archived skill, moveset or technique was lost");
		helper.assertTrue(user.getAttributeValue(Attributes.ATTACK_DAMAGE) > baseAttack,
				"Restoring trained Hamon did not rebuild its breathing attributes");

		restored.setBreathingLevel(61.5F);
		SlotSnapshot newer = PlayerPowerTransitions.exchangeArchived(power, hamon.getId(), saved).orElseThrow();
		helper.assertTrue(newer.power().orElseThrow().powerDataNbt().getFloat("BreathingLevel") == 61.5F
				&& power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow().getBreathingLevel() == 52.375F,
				"A same-type archive must restore the original training and return the newer training");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void archivedPowersRebuildPassivesWithoutAcquisition(GameTestHelper helper) {
		Player user = mockPlayer(helper);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		var vampire = ModPlayerPowers.VAMPIRISM.get();
		var pillar = ModPlayerPowers.PILLAR_MAN.get();
		BloodEconomy blood = VampirismState.get(user).blood();
		blood.setCurrent(143.5F);
		float maxBlood = blood.max();
		double baseAttack = user.getAttributeValue(Attributes.ATTACK_DAMAGE);
		List<PlayLevelSoundEvent> awakening = new ArrayList<>();
		Consumer<PlayLevelSoundEvent.AtEntity> entitySound = event -> {
			if (event.getEntity() == user && isPillarAwakening(event)) {
				awakening.add(event);
			}
		};
		Consumer<PlayLevelSoundEvent.AtPosition> positionSound = event -> {
			if (event.getLevel() == user.level() && event.getPosition().distanceToSqr(user.position()) < 1.0E-10D
					&& isPillarAwakening(event)) {
				awakening.add(event);
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, PlayLevelSoundEvent.AtEntity.class, entitySound);
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, PlayLevelSoundEvent.AtPosition.class, positionSound);
		try {
			PlayerPowerTransitions.exchangeFresh(power, null, vampire).orElseThrow();
			VampirismData vampData = power.getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow();
			helper.assertTrue(blood.current() == 143.5F && vampData.getBloodLevel() == 143.5F,
					"Fresh vampirism changed the authoritative blood or failed to sync its mirror");
			vampData.setVampireFullPower(true, user);

			SlotSnapshot vampArchive = PlayerPowerTransitions.exchangeFresh(power, vampire.getId(), pillar).orElseThrow();
			PillarmanData pillarData = power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
			helper.assertTrue(pillarData.getEnergy() == 0.0F && !user.hasEffect(MobEffects.NIGHT_VISION)
					&& user.getAttributeValue(Attributes.ATTACK_DAMAGE) > baseAttack,
					"Fresh Pillar Man granted energy, kept vampire night vision or skipped its stage attributes");
			pillarData.setEnergy(user, 117.25F);
			blood.setCurrent(61.25F);
			user.setHealth(9.0F);

			SlotSnapshot pillarArchive = PlayerPowerTransitions.exchangeArchived(power, pillar.getId(), vampArchive).orElseThrow();
			VampirismData vampRestored = power.getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow();
			helper.assertTrue(blood.current() == 61.25F && blood.max() == maxBlood && vampRestored.getBloodLevel() == 61.25F,
					"Restoring vampire data replenished or restored stale blood");
			helper.assertTrue(vampRestored.isVampireAtFullPower() && user.hasEffect(MobEffects.NIGHT_VISION)
					&& user.getAttributeValue(Attributes.ATTACK_DAMAGE) == baseAttack,
					"Restoring vampirism lost its stage or night vision, or kept Pillar Man attributes");

			PlayerPowerTransitions.exchangeArchived(power, vampire.getId(), pillarArchive).orElseThrow();
			PillarmanData pillarRestored = power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
			helper.assertTrue(pillarRestored.getEnergy() == 117.25F && user.getHealth() == 9.0F
					&& user.getAttributeValue(Attributes.ATTACK_DAMAGE) > baseAttack && awakening.isEmpty(),
					"Restoring Pillar Man refilled energy or health, skipped its attributes or replayed its awakening sound");

			// The ordinary grant is the positive control for the sound observation.
			power.setPowerType(null);
			power.setPowerType(pillar);
			helper.assertTrue(!awakening.isEmpty(), "The observation did not see the ordinary Pillar Man acquisition sound");
			helper.succeed();
		}
		finally {
			NeoForge.EVENT_BUS.unregister(entitySound);
			NeoForge.EVENT_BUS.unregister(positionSound);
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void reversibleExchangeRespectsTemporaryConversionAndExpectedType(GameTestHelper helper) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(mockPlayer(helper));
		var hamon = ModPlayerPowers.HAMON.get();
		var zombie = ModPlayerPowers.ZOMBIE.get();
		var pillar = ModPlayerPowers.PILLAR_MAN.get();
		PlayerPowerTransitions.exchangeFresh(power, null, hamon).orElseThrow();
		SlotSnapshot savedHamon = PlayerPowerTransitions.snapshotCurrent(power).orElseThrow();

		helper.assertTrue(PlayerPowerTransitions.forceTemporary(power, zombie).isPresent(), "Temporary conversion failed to start");
		helper.assertTrue(power.getPowerType() == zombie && power.getRetainedTemporaryType() == hamon
				&& power.getCurTypeData(ModPlayerPowers.ZOMBIE).orElseThrow().getEnergy() > 0.0F,
				"Temporary conversion lost its native acquisition or retained type");
		helper.assertTrue(PlayerPowerTransitions.snapshotCurrent(power).isEmpty()
				&& PlayerPowerTransitions.exchangeFresh(power, zombie.getId(), pillar).isEmpty()
				&& PlayerPowerTransitions.exchangeArchived(power, zombie.getId(), savedHamon).isEmpty()
				&& power.getPowerType() == zombie && power.getRetainedTemporaryType() == hamon,
				"An exchange interfered with an active temporary conversion");
		helper.assertTrue(PlayerPowerTransitions.restore(power) && power.getPowerType() == hamon,
				"The original temporary conversion stopped restoring normally");
		helper.assertTrue(PlayerPowerTransitions.exchangeFresh(power, hamon.getId(), hamon).isEmpty(),
				"An exchange unexpectedly replaced the currently active type with fresh data of that type");

		power.setPowerType(null);
		power.setPowerType(zombie);
		helper.assertTrue(PlayerPowerTransitions.exchangeFresh(power, hamon.getId(), pillar).isEmpty()
				&& PlayerPowerTransitions.exchangeArchived(power, hamon.getId(), savedHamon).isEmpty()
				&& power.getPowerType() == zombie && power.heldTypes().equals(List.of(zombie)),
				"A stale expectation overrode a native power change");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void externallyOwnedConversionBlocksExchange(GameTestHelper helper) {
		Player user = mockPlayer(helper);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		var zombie = ModPlayerPowers.ZOMBIE.get();
		var hamon = ModPlayerPowers.HAMON.get();
		AtomicBoolean converted = new AtomicBoolean();
		try (var registration = PlayerPowerTransitions.registerExchangeBlocker(
				JojoMod.resLoc("test_external_zombie_conversion"), entity -> entity == user && converted.get())) {
			// Zombie Orders grants zombie normally when there was no original power, then records ownership itself.
			power.setPowerType(zombie);
			converted.set(true);
			helper.assertTrue(power.getRetainedTemporaryType() == null, "Test setup registered a core temporary conversion");
			helper.assertTrue(PlayerPowerTransitions.snapshotCurrent(power).isEmpty()
					&& PlayerPowerTransitions.exchangeFresh(power, zombie.getId(), hamon).isEmpty()
					&& PlayerPowerTransitions.exchangeArchived(power, zombie.getId(), SlotSnapshot.empty()).isEmpty()
					&& power.getPowerType() == zombie, "The exchange overrode an externally owned conversion");
			converted.set(false);
			SlotSnapshot displaced = PlayerPowerTransitions.exchangeFresh(power, zombie.getId(), hamon).orElseThrow();
			helper.assertTrue(zombie.getId().equals(displaced.powerTypeId()) && power.getPowerType() == hamon,
					"Exchange remained blocked after the external conversion ended");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void failedExchangeRestoresOriginalDataAndPassives(GameTestHelper helper) {
		Player user = mockPlayer(helper);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		var pillar = ModPlayerPowers.PILLAR_MAN.get();
		var hamon = ModPlayerPowers.HAMON.get();
		PlayerPowerTransitions.exchangeFresh(power, null, pillar).orElseThrow();
		PillarmanData original = power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
		original.setEnergy(user, 17.25F);
		float maxHealth = user.getMaxHealth();
		user.setHealth(maxHealth - 1.0F);
		double attack = user.getAttributeValue(Attributes.ATTACK_DAMAGE);

		CompoundTag cooldowns = new CompoundTag();
		// Legal native NBT, but too long for the live ability-cooldown packet.
		cooldowns.putIntArray("a".repeat(257), new int[] { 3, 3 });
		CompoundTag invalidSync = new CompoundTag();
		invalidSync.putFloat("BreathingLevel", 50.0F);
		invalidSync.put("HamonAbilityCooldowns", cooldowns);
		SlotSnapshot malformed = SlotSnapshot.of(hamon.getId(), invalidSync);
		helper.assertTrue(PlayerPowerTransitions.exchangeArchived(power, pillar.getId(), malformed).isEmpty(),
				"The exchange committed an unsynchronizable native payload");
		helper.assertTrue(power.getPowerType() == pillar && power.getCurTypeData() == original
				&& original.getEnergy() == 17.25F && power.peekTypeDataNbt(hamon.getId()).isEmpty(),
				"Failed exchange lost or replaced the original slot data");
		helper.assertTrue(user.getMaxHealth() == maxHealth && user.getHealth() == maxHealth - 1.0F
				&& user.getAttributeValue(Attributes.ATTACK_DAMAGE) == attack,
				"Failed exchange left the replacement's passives or lost the original's health and attributes");
		helper.succeed();
	}

	private static Player mockPlayer(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		user.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		return user;
	}

	private static boolean isPillarAwakening(PlayLevelSoundEvent event) {
		return event.getSound() != null && event.getSound().value() == ModSoundEvents.PILLAR_MAN_AWAKENING.get();
	}
}
