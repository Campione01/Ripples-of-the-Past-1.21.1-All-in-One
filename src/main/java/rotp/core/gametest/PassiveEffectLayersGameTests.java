package rotp.core.gametest;

import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.BloodEconomy;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R778: a power's endless effects where a potion, a beacon, a command or a Stand gives the same one. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PassiveEffectLayersGameTests {
	// a vampire of full power on hard with all its blood, and with half of it
	private static final int STRENGTH_FULL = 2;
	private static final int STRENGTH_HALF = 0;
	private static final int SPEED_FULL = 3;
	private static final int REGENERATION_FULL = 4;
	private static final int REGENERATION_HALF = 3;
	private static final int HEALTH_BOOST = 14;

	private PassiveEffectLayersGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whatABeaconHasTouchedGoesWithThePower(GameTestHelper helper) {
		onHard(helper, s -> {
			double attack = s.user.getAttributeValue(Attributes.ATTACK_DAMAGE);
			s.becomeVampire();
			s.user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 340, STRENGTH_FULL, true, true));
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 340, 0, true, true));
			s.check(MobEffects.DAMAGE_BOOST, STRENGTH_FULL, true, "a beacon's strength as strong as the vampire's");
			s.check(MobEffects.MOVEMENT_SPEED, SPEED_FULL, true, "a beacon's weaker speed");
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(s.user.getActiveEffects().isEmpty() && s.user.getAttributeValue(Attributes.ATTACK_DAMAGE) == attack,
					"the lost vampirism left " + s.user.getActiveEffects() + " and an attack of "
							+ s.user.getAttributeValue(Attributes.ATTACK_DAMAGE) + ", before it " + attack);
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStrongerPotionRunsOutByItself(GameTestHelper helper) {
		onHard(helper, s -> {
			s.becomeVampire();
			s.user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 3, 4));
			s.tickEffects(3);
			s.check(MobEffects.DAMAGE_BOOST, STRENGTH_FULL, false, "while the vampirism is held, after the potion");

			s.user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 3, 4));
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.DAMAGE_BOOST, 4, true, "the potion once the vampirism is lost");
			helper.assertTrue(s.user.getEffect(MobEffects.DAMAGE_BOOST).getDuration() == 3, "the potion's rest of time changed");
			s.tickEffects(3);
			helper.assertTrue(!s.user.hasEffect(MobEffects.DAMAGE_BOOST),
					"after the potion the lost vampirism's strength came up: " + s.user.getActiveEffects());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whatWasThereBeforeThePowerOutlastsIt(GameTestHelper helper) {
		onHard(helper, s -> {
			// as /effect give @s strength infinite 0 true
			s.user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, MobEffectInstance.INFINITE_DURATION, 0, false, false));
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 3, 5));
			s.user.addEffect(new MobEffectInstance(MobEffects.JUMP, MobEffectInstance.INFINITE_DURATION, 5, false, false));
			s.becomeVampire();
			s.check(MobEffects.DAMAGE_BOOST, STRENGTH_FULL, false, "over an operator's weaker strength");
			s.check(MobEffects.MOVEMENT_SPEED, 5, true, "a stronger potion drunk before the vampirism");
			s.tickEffects(3);
			s.check(MobEffects.MOVEMENT_SPEED, SPEED_FULL, false, "after that potion");
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.DAMAGE_BOOST, 0, false, "the operator's strength once the vampirism is lost");
			s.check(MobEffects.JUMP, 5, false, "the operator's jump boost once the vampirism is lost");
			helper.assertTrue(s.user.getActiveEffects().size() == 2
							&& s.user.getEffect(MobEffects.DAMAGE_BOOST).isInfiniteDuration()
							&& s.user.getEffect(MobEffects.JUMP).isInfiniteDuration(),
					"left: " + s.user.getActiveEffects());
		});
	}

	/** Scary Monsters gives its forms' speed and jump this way: shown, for Integer.MAX_VALUE ticks. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anothersEndlessEffectIsNotTakenForThePowers(GameTestHelper helper) {
		onHard(helper, s -> {
			s.becomeVampire();
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, Integer.MAX_VALUE, 2, false, false, true));
			s.user.addEffect(new MobEffectInstance(MobEffects.JUMP, Integer.MAX_VALUE, 5, false, false, true));
			s.halveBlood();
			s.check(MobEffects.MOVEMENT_SPEED, 2, true, "another's endless speed once the vampire's is weaker");
			s.check(MobEffects.JUMP, 5, true, "another's endless and stronger jump boost as the blood falls");
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.MOVEMENT_SPEED, 2, true, "another's endless speed once the vampirism is lost");
			s.check(MobEffects.JUMP, 5, true, "another's endless jump boost once the vampirism is lost");
			s.user.removeEffect(MobEffects.MOVEMENT_SPEED);
			s.user.removeEffect(MobEffects.JUMP);
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left beneath them: " + s.user.getActiveEffects());
		});
	}

	/** Until R777 a power's own effect began with Integer.MAX_VALUE ticks. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anOldSavesEffectGoesWithThePower(GameTestHelper helper) {
		onHard(helper, s -> {
			s.becomeVampire();
			s.user.forceAddEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, Integer.MAX_VALUE - 72_000, 0, false, false, false), null);
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left after the power: " + s.user.getActiveEffects());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aTouchedEffectFallsWithItsLevel(GameTestHelper helper) {
		onHard(helper, s -> {
			s.becomeVampire();
			s.user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 340, STRENGTH_FULL, true, true));
			s.user.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 3, 5));
			s.halveBlood();
			helper.assertTrue(s.level(MobEffects.DAMAGE_BOOST) == STRENGTH_HALF,
					"with half its blood the vampire keeps the strength of all of it: " + s.user.getActiveEffects());
			s.check(MobEffects.REGENERATION, 5, true, "the stronger potion as the blood falls");
			s.tickEffects(3);
			s.check(MobEffects.REGENERATION, REGENERATION_HALF, false, "after the potion");
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void milkTakesThePotionAndLeavesWhatThePowerGives(GameTestHelper helper) {
		onHard(helper, s -> {
			s.becomeVampire();
			s.user.setHealth(s.user.getMaxHealth());
			float health = s.user.getHealth();
			s.user.addEffect(new MobEffectInstance(MobEffects.HEALTH_BOOST, 600, HEALTH_BOOST));
			s.user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 4));
			s.user.addEffect(new MobEffectInstance(MobEffects.LUCK, 600));
			s.user.removeEffectsCuredBy(EffectCures.MILK);
			s.check(MobEffects.HEALTH_BOOST, HEALTH_BOOST, false, "after milk");
			s.check(MobEffects.DAMAGE_BOOST, STRENGTH_FULL, false, "after milk");
			helper.assertTrue(!s.user.hasEffect(MobEffects.LUCK) && s.user.getHealth() == health,
					"after milk: " + s.user.getActiveEffects() + ", health " + s.user.getHealth() + " of " + health);
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left after the power: " + s.user.getActiveEffects());
		});
	}

	/** As Whitesnake, Soft &amp; Wet and The World Over Heaven take an effect off somebody, to keep it or to hand it on. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whoTakesAnEffectGetsWhatIsNotThePowers(GameTestHelper helper) {
		onHard(helper, s -> {
			s.becomeVampire();
			helper.assertTrue(PassiveEffects.ofOthers(s.user.getEffect(MobEffects.JUMP)) == null
							&& !s.user.removeEffect(MobEffects.JUMP) && s.user.hasEffect(MobEffects.JUMP),
					"the vampire's own jump boost could be taken: " + s.user.getActiveEffects());

			s.user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 4));
			MobEffectInstance taken = PassiveEffects.ofOthers(s.user.getEffect(MobEffects.DAMAGE_BOOST));
			helper.assertTrue(taken != null && taken.getAmplifier() == 4 && taken.getDuration() == 600 && taken.hiddenEffect == null,
					"of the potion over the vampire's strength was handed on: " + taken);
			helper.assertTrue(s.user.removeEffect(MobEffects.DAMAGE_BOOST), "the potion went, and the answer was that nothing did");
			s.check(MobEffects.DAMAGE_BOOST, STRENGTH_FULL, false, "once the potion is taken");
		});
	}

	/** As Scary Monsters gives back at the end of a form what the form had covered. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aCopyPutBackIsSettledByThePowersOfToday(GameTestHelper helper) {
		onHard(helper, s -> {
			s.becomeVampire();
			MobEffectInstance speed = new MobEffectInstance(s.user.getEffect(MobEffects.MOVEMENT_SPEED));
			MobEffectInstance strength = new MobEffectInstance(s.user.getEffect(MobEffects.DAMAGE_BOOST));
			s.halveBlood();
			s.user.addEffect(strength);
			PassiveEffects.settle(s.user, MobEffects.DAMAGE_BOOST);
			s.check(MobEffects.DAMAGE_BOOST, STRENGTH_HALF, false, "the strength of all its blood put back at half of it");

			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			speed.hiddenEffect = new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 340, 0);
			s.user.addEffect(speed);
			PassiveEffects.settle(s.user, MobEffects.MOVEMENT_SPEED);
			s.check(MobEffects.MOVEMENT_SPEED, 0, true, "the potion that lay beneath the lost vampirism's speed in the copy");
			s.user.removeEffect(MobEffects.MOVEMENT_SPEED);
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left: " + s.user.getActiveEffects());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandsGrantOverItGoesAlone(GameTestHelper helper) {
		onHard(helper, s -> {
			UUID grant = UUID.randomUUID();
			s.becomeVampire();
			StandStatusOrigins.apply(s.user, new MobEffectInstance(MobEffects.REGENERATION, 200, 6), null, grant);
			s.halveBlood();
			s.check(MobEffects.REGENERATION, 6, true, "a Stand's stronger regeneration as the blood falls");
			StandStatusOrigins.clearGrant(s.user, grant);
			s.check(MobEffects.REGENERATION, REGENERATION_HALF, false, "once the Stand takes its own back");

			StandStatusOrigins.apply(s.user, new MobEffectInstance(MobEffects.REGENERATION, 200, 6), null, grant);
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.REGENERATION, 6, true, "the Stand's regeneration once the vampirism is lost");
			StandStatusOrigins.clearGrant(s.user, grant);
			helper.assertTrue(s.user.getActiveEffects().isEmpty(),
					"with the Stand's grant gone the lost vampirism's came back: " + s.user.getActiveEffects());
		});
	}


	/** The difficulty is set and restored in this call, no tick sees the change. */
	private static void onHard(GameTestHelper helper, Consumer<Scene> scene) {
		MinecraftServer server = helper.getLevel().getServer();
		Difficulty before = helper.getLevel().getDifficulty();
		Scene s = new Scene(helper);
		try {
			server.setDifficulty(Difficulty.HARD, true);
			scene.accept(s);
			helper.succeed();
		}
		finally {
			server.setDifficulty(before, true);
			s.user.discard();
		}
	}

	private static final class Scene {
		private final GameTestHelper helper;
		private final Player user;
		private final PlayerPower power;

		private Scene(GameTestHelper helper) {
			this.helper = helper;
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			user.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
			user.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the test player");
			power = PowerClass.PLAYER_POWER.attachGet(user);
		}

		private void becomeVampire() {
			power.givePower(ModPlayerPowers.VAMPIRISM.get());
			setBlood(1.0F);
			VampirismData vampire = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
			vampire.setVampireFullPower(true, user);
			power.tick();
			helper.assertTrue(vampire.bloodLevel(user) == 7, "fixture: the vampire's blood level is " + vampire.bloodLevel(user));
		}

		private void halveBlood() {
			setBlood(0.5F);
			power.tick();
		}

		private void setBlood(float share) {
			BloodEconomy blood = VampirismState.get(user).blood();
			blood.setCurrent(blood.max() * share);
		}

		private void tickEffects(int ticks) {
			for (int i = 0; i < ticks; i++) {
				user.baseTick();
			}
		}

		private int level(Holder<MobEffect> effect) {
			MobEffectInstance instance = user.getEffect(effect);
			return instance != null ? instance.getAmplifier() : -1;
		}

		private void check(Holder<MobEffect> effect, int amplifier, boolean shown, String when) {
			MobEffectInstance instance = user.getEffect(effect);
			helper.assertTrue(level(effect) == amplifier && instance.showIcon() == shown,
					when + ": " + effect.getRegisteredName() + " is " + instance + ", not of level " + amplifier + (shown ? " and shown" : " and hidden"));
		}
	}
}
