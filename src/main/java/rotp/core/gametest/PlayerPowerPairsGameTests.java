package rotp.core.gametest;

import java.util.Optional;

import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.vampirism.BloodEconomy;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.ModCriteriaTriggers.PowerCondition;
import rotp.core.init.ModCriteriaTriggers.PowerTypeCondition;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R778: what two powers of one body do to each other. In 1.16.5 no two could meet. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerPowerPairsGameTests {
	private static final short KEY = 9;

	private PlayerPowerPairsGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void ofEachNativeGiftTheHighestCounts(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		Difficulty before = helper.getLevel().getDifficulty();
		Player user = user(helper);
		try {
			// set and restored in this call, no tick sees the change
			server.setDifficulty(Difficulty.HARD, true);
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			BloodEconomy blood = VampirismState.get(user).blood();
			blood.setCurrent(blood.max());
			power.tick();
			float human = 20.0F;
			int vampireHealing = NativeGifts.level(user, NativeGift.HEALING);
			helper.assertTrue(user.getMaxHealth() == human + 60.0F && vampireHealing > 2, "a full vampire on hard has "
					+ user.getMaxHealth() + " health at most and heals at level " + vampireHealing);

			power.givePower(ModPlayerPowers.ZOMBIE.get());
			helper.assertTrue(user.getMaxHealth() == human + 60.0F, "a zombie's health counts beside the vampire's: " + user.getMaxHealth());
			power.givePower(ModPlayerPowers.PILLAR_MAN.get());
			power.tick();
			PillarmanData pillarMan = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			pillarMan.setEvolutionStage(2, user);
			power.tick();
			// the Pillar Man's own health is no such gift and has always come on top
			helper.assertTrue(user.getMaxHealth() == human + 60.0F + 40.0F, "beside the vampire a Pillar Man has " + user.getMaxHealth());
			helper.assertTrue(level(user, MobEffects.NIGHT_VISION) == 0 && NativeGifts.level(user, NativeGift.HEALING) == vampireHealing,
					"beside the vampire the Pillar Man heals at level " + NativeGifts.level(user, NativeGift.HEALING));

			power.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(user.getMaxHealth() == human + 28.0F + 40.0F && level(user, MobEffects.NIGHT_VISION) == 0
					&& NativeGifts.level(user, NativeGift.HEALING) == 2, "the cured vampire took the others' gifts along: "
					+ user.getMaxHealth() + " health, healing " + NativeGifts.level(user, NativeGift.HEALING));
			user.removeEffectsCuredBy(EffectCures.MILK);
			helper.assertTrue(user.getMaxHealth() == human + 28.0F + 40.0F && NativeGifts.level(user, NativeGift.HEALING) == 2,
					"milk left " + user.getMaxHealth() + " health");
			power.takePower(ModPlayerPowers.ZOMBIE.get());
			helper.assertTrue(user.getMaxHealth() == human + 40.0F && level(user, MobEffects.NIGHT_VISION) == 0,
					"the zombie's gifts outlast it: " + user.getMaxHealth() + " health");
			power.setPowerType(null);
			helper.assertTrue(user.getActiveEffects().isEmpty() && user.getMaxHealth() == human,
					"left after the last power: " + user.getActiveEffects() + ", " + user.getMaxHealth() + " health");
			helper.succeed();
		}
		finally {
			server.setDifficulty(before, true);
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void vampireWithoutBloodHealsOnThePillarMansEnergy(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			PillarmanData pillarMan = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			pillarMan.setEvolutionStage(2, user);
			pillarMan.setEnergy(user, 500.0F);
			power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			BloodEconomy blood = VampirismState.get(user).blood();
			blood.setCurrent(400.0F);

			user.setHealth(5.0F);
			user.heal(2.0F);
			helper.assertTrue(user.getHealth() == 7.0F && blood.current() < 400.0F && pillarMan.getEnergy() == 500.0F,
					"with blood: health " + user.getHealth() + ", blood " + blood.current() + ", energy " + pillarMan.getEnergy());
			blood.setCurrent(0.0F);
			user.heal(2.0F);
			helper.assertTrue(user.getHealth() == 9.0F && pillarMan.getEnergy() < 500.0F,
					"without blood: health " + user.getHealth() + ", energy " + pillarMan.getEnergy());
			pillarMan.setEnergy(user, 0.0F);
			user.heal(2.0F);
			helper.assertTrue(user.getHealth() == 9.0F, "without blood and energy the body healed to " + user.getHealth());
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theStrongestBodySoftensAFall(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			float pillarManFall = fall(user);
			helper.assertTrue(pillarManFall < 20.0F, "a Pillar Man falls as deep as anybody");
			power.setPowerType(ModPlayerPowers.HAMON.get());
			helper.assertTrue(!power.isLeapUnlocked() && fall(user) == pillarManFall,
					"with an untrained Hamon chosen the Pillar Man's fall of 20 counts " + fall(user) + ", not " + pillarManFall);
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theStrongestLeapThereIsEnergyForIsMadeAndPaid(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			helper.assertTrue(power.leapingPower() == null, "an untrained Hamon user leaps");
			power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			PlayerPower vampire = power.heldPower(ModPlayerPowers.VAMPIRISM.get());
			PlayerPower ofHamon = power.heldPower(ModPlayerPowers.HAMON.get());
			HamonData hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			hamon.learnSkill(ModHamonSkills.JUMP.get());
			// an empty bar is not enough: its moves then draw on the breath
			hamon.setBreathStability(0.0F);
			hamon.setEnergy(0.0F);
			helper.assertTrue(power.leapingPower() == vampire, "without energy for Hamon's leap the vampire's is not made");

			hamon.setBreathStability(hamon.getMaxBreathStability());
			hamon.setEnergy(hamon.getMaxBreathStability());
			float energy = hamon.getEnergy();
			helper.assertTrue(power.getPowerType() == ModPlayerPowers.VAMPIRISM.get() && power.leapingPower() == ofHamon,
					"a new vampire's weak leap is made although Hamon's is stronger");
			user.setOnGround(true);
			helper.assertTrue(ClNoParamsPacket.onPlayerPowerLeap(user), "the server refused Hamon's leap with the vampire chosen");
			helper.assertTrue(hamon.getEnergy() < energy && power.getLeapCooldown() == ofHamon.getLeapCooldownPeriod(),
					"Hamon's leap cost " + (energy - hamon.getEnergy()) + " and left a cooldown of " + power.getLeapCooldown());
			helper.assertTrue(power.leapingPower() == ofHamon && !power.leapingPower().canLeap(),
					"during the one cooldown another power leaps");

			power.setLeapCooldown(0);
			hamon.setEnergy(hamon.getMaxBreathStability());
			hamon.learnSkill(ModHamonSkills.AFTERIMAGES.get());
			power.givePower(ModPlayerPowers.PILLAR_MAN.get());
			PlayerPower pillarMan = power.heldPower(ModPlayerPowers.PILLAR_MAN.get());
			helper.assertTrue(pillarMan.leapStrength() == ofHamon.leapStrength() && power.leapingPower() == pillarMan,
					"of two leaps as strong the one that costs energy is made: Pillar Man " + pillarMan.leapStrength()
							+ ", Hamon " + ofHamon.leapStrength());
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPowerThatIsNotTheMainOneIsStillSeen(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			power.setPowerType(ModPlayerPowers.HAMON.get());
			helper.assertTrue(CoreWeaknesses.hasResolveVulnerability(user), "a vampire with Hamon chosen lost the vampire's weakness");
			helper.assertTrue(condition(ModPlayerPowers.VAMPIRISM.get()).matches(user) && condition(ModPlayerPowers.HAMON.get()).matches(user)
					&& !condition(ModPlayerPowers.ZOMBIE.get()).matches(user),
					"a data pack's condition on a power asks something else than what is held");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void hamonDoesNotHealItsUndeadUser(GameTestHelper helper) {
		Player living = user(helper);
		Player zombie = user(helper);
		try {
			PowerClass.PLAYER_POWER.attachGet(living).setPowerType(ModPlayerPowers.HAMON.get());
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(zombie);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			power.setPowerType(ModPlayerPowers.ZOMBIE.get());
			holdHealing(helper, living);
			holdHealing(helper, zombie);
			helper.assertTrue(living.hasEffect(MobEffects.REGENERATION) && !zombie.hasEffect(MobEffects.REGENERATION),
					"Hamon Healing: a living user " + living.getActiveEffects() + ", a zombie " + zombie.getActiveEffects());
			helper.succeed();
		}
		finally {
			living.discard();
			zombie.discard();
		}
	}


	private static void holdHealing(GameTestHelper helper, Player user) {
		HamonData hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
		hamon.learnSkill(ModHamonSkills.HEALING.get());
		hamon.setBreathStability(hamon.getMaxBreathStability());
		hamon.setEnergy(hamon.getMaxEnergy());
		float energy = hamon.getEnergy();
		EntityActionAbility healing = (EntityActionAbility) PlayerPower.get(user).getAbility("hamon_healing");
		LivingComponentAction component = LivingComponentAction.getComponent(user);
		EntityActionInstance action = healing.initActionOnAbilityUse(helper.getLevel(), user, user, null);
		EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
		try {
			component.setAction(action, user, SyncType.NO_SYNC);
			input.heldKeys.put(KEY, new HeldInputEntry(KEY, 1L, PowerClass.PLAYER_POWER, action));
			for (int tick = 0; tick < 4; tick++) {
				user.tickCount++;
				component.tick();
			}
			helper.assertTrue(hamon.getEnergy() < energy, "Hamon Healing was not held");
		}
		finally {
			input.heldKeys.clear();
			component.setAction(null, SyncType.NO_SYNC);
		}
	}

	private static float fall(Player user) {
		LivingFallEvent event = new LivingFallEvent(user, 20.0F, 1.0F);
		NeoForge.EVENT_BUS.post(event);
		return event.getDistance();
	}

	private static PowerCondition condition(PlayerPowerType<?> type) {
		return new PowerCondition(Optional.empty(), new PowerTypeCondition(false, Optional.of(type.getId())), Optional.empty());
	}

	private static int level(Player user, Holder<MobEffect> effect) {
		MobEffectInstance instance = user.getEffect(effect);
		return instance != null ? instance.getAmplifier() : -1;
	}

	private static Player user(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		user.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		user.setNoGravity(true);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the test player");
		return user;
	}
}
