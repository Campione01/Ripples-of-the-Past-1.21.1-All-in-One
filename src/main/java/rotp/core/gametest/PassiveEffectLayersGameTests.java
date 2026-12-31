package rotp.core.gametest;

import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.VampirismData;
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

/**
 * R778: a power's endless effects where a potion, a command or a Stand gives the same one. Since the owner's word of
 * 2026-12-31 what helps its holder is no effect any more (NativeGiftsGameTests); what is left are the signs of a vampire's
 * cure in its last stage: weaker, slower, worse at digging, the more so the easier the game.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PassiveEffectLayersGameTests {
	private static final int ON_EASY = 2;
	private static final int ON_NORMAL = 1;

	private PassiveEffectLayersGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whatAPotionHasTouchedGoesWithThePower(GameTestHelper helper) {
		onEasy(helper, s -> {
			double attack = s.user.getAttributeValue(Attributes.ATTACK_DAMAGE);
			s.becomeVampireInCure();
			s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 340, ON_EASY, true, true));
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 340, 0, true, true));
			s.check(MobEffects.WEAKNESS, ON_EASY, true, "a potion's weakness as strong as the cure's");
			s.check(MobEffects.MOVEMENT_SLOWDOWN, ON_EASY, true, "a potion's lesser slowness");
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(s.user.getActiveEffects().isEmpty() && s.user.getAttributeValue(Attributes.ATTACK_DAMAGE) == attack,
					"the lost vampirism left " + s.user.getActiveEffects() + " and an attack of "
							+ s.user.getAttributeValue(Attributes.ATTACK_DAMAGE) + ", before it " + attack);
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStrongerPotionRunsOutByItself(GameTestHelper helper) {
		onEasy(helper, s -> {
			s.becomeVampireInCure();
			s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 3, 4));
			s.tickEffects(3);
			s.check(MobEffects.WEAKNESS, ON_EASY, false, "while the vampirism is held, after the potion");

			s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 3, 4));
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.WEAKNESS, 4, true, "the potion once the vampirism is lost");
			helper.assertTrue(s.user.getEffect(MobEffects.WEAKNESS).getDuration() == 3, "the potion's rest of time changed");
			s.tickEffects(3);
			helper.assertTrue(!s.user.hasEffect(MobEffects.WEAKNESS),
					"after the potion the lost vampirism's weakness came up: " + s.user.getActiveEffects());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whatWasThereBeforeThePowerOutlastsIt(GameTestHelper helper) {
		onEasy(helper, s -> {
			// as /effect give @s weakness infinite 0 true
			s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, MobEffectInstance.INFINITE_DURATION, 0, false, false));
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 3, 5));
			s.user.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, MobEffectInstance.INFINITE_DURATION, 5, false, false));
			s.becomeVampireInCure();
			s.check(MobEffects.WEAKNESS, ON_EASY, false, "over an operator's lesser weakness");
			s.check(MobEffects.MOVEMENT_SLOWDOWN, 5, true, "a stronger potion drunk before the cure");
			s.tickEffects(3);
			s.check(MobEffects.MOVEMENT_SLOWDOWN, ON_EASY, false, "after that potion");
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.WEAKNESS, 0, false, "the operator's weakness once the vampirism is lost");
			s.check(MobEffects.DIG_SLOWDOWN, 5, false, "the operator's mining fatigue once the vampirism is lost");
			helper.assertTrue(s.user.getActiveEffects().size() == 2
							&& s.user.getEffect(MobEffects.WEAKNESS).isInfiniteDuration()
							&& s.user.getEffect(MobEffects.DIG_SLOWDOWN).isInfiniteDuration(),
					"left: " + s.user.getActiveEffects());
		});
	}

	/** Shown, for Integer.MAX_VALUE ticks, as other mods give what is to last. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anothersEndlessEffectIsNotTakenForThePowers(GameTestHelper helper) {
		onEasy(helper, s -> {
			s.becomeVampireInCure();
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Integer.MAX_VALUE, ON_NORMAL, false, false, true));
			s.user.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, Integer.MAX_VALUE, 5, false, false, true));
			s.turnNormal();
			s.check(MobEffects.MOVEMENT_SLOWDOWN, ON_NORMAL, true, "another's endless slowness once the cure's is no stronger");
			s.check(MobEffects.DIG_SLOWDOWN, 5, true, "another's endless and stronger mining fatigue as the cure's falls");
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.MOVEMENT_SLOWDOWN, ON_NORMAL, true, "another's endless slowness once the vampirism is lost");
			s.check(MobEffects.DIG_SLOWDOWN, 5, true, "another's endless mining fatigue once the vampirism is lost");
			s.user.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
			s.user.removeEffect(MobEffects.DIG_SLOWDOWN);
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left beneath them: " + s.user.getActiveEffects());
		});
	}

	/** Until R777 a power's own effect began with Integer.MAX_VALUE ticks. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anOldSavesEffectGoesWithThePower(GameTestHelper helper) {
		onEasy(helper, s -> {
			s.becomeVampireInCure();
			s.user.forceAddEffect(new MobEffectInstance(MobEffects.WEAKNESS, Integer.MAX_VALUE - 72_000, ON_EASY, false, false, false), null);
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left after the power: " + s.user.getActiveEffects());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aTouchedEffectFallsWithItsLevel(GameTestHelper helper) {
		onEasy(helper, s -> {
			s.becomeVampireInCure();
			s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 340, ON_EASY, true, true));
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 3, 5));
			s.turnNormal();
			helper.assertTrue(s.level(MobEffects.WEAKNESS) == ON_NORMAL,
					"on normal the cure keeps the weakness of easy: " + s.user.getActiveEffects());
			s.check(MobEffects.MOVEMENT_SLOWDOWN, 5, true, "the stronger potion as the cure's level falls");
			s.tickEffects(3);
			s.check(MobEffects.MOVEMENT_SLOWDOWN, ON_NORMAL, false, "after the potion");
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void milkTakesThePotionAndLeavesWhatThePowerGives(GameTestHelper helper) {
		onEasy(helper, s -> {
			s.becomeVampireInCure();
			s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600, ON_EASY));
			s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 4));
			s.user.addEffect(new MobEffectInstance(MobEffects.LUCK, 600));
			s.user.removeEffectsCuredBy(EffectCures.MILK);
			s.check(MobEffects.MOVEMENT_SLOWDOWN, ON_EASY, false, "after milk");
			s.check(MobEffects.WEAKNESS, ON_EASY, false, "after milk");
			helper.assertTrue(!s.user.hasEffect(MobEffects.LUCK), "after milk: " + s.user.getActiveEffects());
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left after the power: " + s.user.getActiveEffects());
		});
	}

	/** As Whitesnake, Soft &amp; Wet and The World Over Heaven take an effect off somebody, to keep it or to hand it on. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whoTakesAnEffectGetsWhatIsNotThePowers(GameTestHelper helper) {
		onEasy(helper, s -> {
			s.becomeVampireInCure();
			helper.assertTrue(PassiveEffects.ofOthers(s.user.getEffect(MobEffects.DIG_SLOWDOWN)) == null
							&& !s.user.removeEffect(MobEffects.DIG_SLOWDOWN) && s.user.hasEffect(MobEffects.DIG_SLOWDOWN),
					"the cure's own mining fatigue could be taken: " + s.user.getActiveEffects());

			s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 4));
			MobEffectInstance taken = PassiveEffects.ofOthers(s.user.getEffect(MobEffects.WEAKNESS));
			helper.assertTrue(taken != null && taken.getAmplifier() == 4 && taken.getDuration() == 600 && taken.hiddenEffect == null,
					"of the potion over the cure's weakness was handed on: " + taken);
			helper.assertTrue(s.user.removeEffect(MobEffects.WEAKNESS), "the potion went, and the answer was that nothing did");
			s.check(MobEffects.WEAKNESS, ON_EASY, false, "once the potion is taken");
		});
	}

	/** As a rewind or the end of a form gives back what somebody carried before. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aCopyPutBackIsSettledByThePowersOfToday(GameTestHelper helper) {
		onEasy(helper, s -> {
			s.becomeVampireInCure();
			MobEffectInstance slowness = new MobEffectInstance(s.user.getEffect(MobEffects.MOVEMENT_SLOWDOWN));
			MobEffectInstance weakness = new MobEffectInstance(s.user.getEffect(MobEffects.WEAKNESS));
			s.turnNormal();
			s.user.addEffect(weakness);
			PassiveEffects.settle(s.user, MobEffects.WEAKNESS);
			s.check(MobEffects.WEAKNESS, ON_NORMAL, false, "the weakness of easy put back on normal");

			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			slowness.hiddenEffect = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 340, 0);
			s.user.addEffect(slowness);
			PassiveEffects.settle(s.user, MobEffects.MOVEMENT_SLOWDOWN);
			s.check(MobEffects.MOVEMENT_SLOWDOWN, 0, true, "the potion that lay beneath the lost vampirism's slowness in the copy");
			s.user.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
			helper.assertTrue(s.user.getActiveEffects().isEmpty(), "left: " + s.user.getActiveEffects());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandsGrantOverItGoesAlone(GameTestHelper helper) {
		onEasy(helper, s -> {
			UUID grant = UUID.randomUUID();
			s.becomeVampireInCure();
			StandStatusOrigins.apply(s.user, new MobEffectInstance(MobEffects.WEAKNESS, 200, 6), null, grant);
			s.turnNormal();
			s.check(MobEffects.WEAKNESS, 6, true, "a Stand's stronger weakness as the cure's falls");
			StandStatusOrigins.clearGrant(s.user, grant);
			s.check(MobEffects.WEAKNESS, ON_NORMAL, false, "once the Stand takes its own back");

			StandStatusOrigins.apply(s.user, new MobEffectInstance(MobEffects.WEAKNESS, 200, 6), null, grant);
			s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
			s.check(MobEffects.WEAKNESS, 6, true, "the Stand's weakness once the vampirism is lost");
			StandStatusOrigins.clearGrant(s.user, grant);
			helper.assertTrue(s.user.getActiveEffects().isEmpty(),
					"with the Stand's grant gone the lost vampirism's came back: " + s.user.getActiveEffects());
		});
	}


	/** The difficulty is set and restored in this call, no tick sees the change. */
	private static void onEasy(GameTestHelper helper, Consumer<Scene> scene) {
		MinecraftServer server = helper.getLevel().getServer();
		Difficulty before = helper.getLevel().getDifficulty();
		Scene s = new Scene(helper);
		try {
			server.setDifficulty(Difficulty.EASY, true);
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

		// no tick of the power: in this stage one may bring the cure's nausea by chance
		private void becomeVampireInCure() {
			power.givePower(ModPlayerPowers.VAMPIRISM.get());
			vampire().setCuringTicks(user, Integer.MAX_VALUE);
			helper.assertTrue(vampire().getCuringStage(user) == 4, "fixture: the cure is in stage " + vampire().getCuringStage(user));
		}

		private void turnNormal() {
			helper.getLevel().getServer().setDifficulty(Difficulty.NORMAL, true);
			vampire().setVampireFullPower(!vampire().isVampireAtFullPower(), user);
		}

		private VampirismData vampire() {
			return PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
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
