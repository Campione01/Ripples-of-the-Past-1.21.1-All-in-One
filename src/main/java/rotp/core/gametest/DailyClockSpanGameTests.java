package rotp.core.gametest;

import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.DailyClock;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.time.DailyClockState;
import rotp.core.subsystems.timestop.TimeStopLearning;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * DESIGN C.2, the core's daily-hook rule: an accelerated span (a level's TIME rate above 1) is one day change for the
 * daily hooks, however many days it crosses, and a gap shorter than DailyClock.SPAN_GAP_TICKS (Made in Heaven's
 * cinematic between its climb and its catch-up) does not split it. Before the rule a climb fired one time-stop training
 * decay and one Hamon training day per day it crossed, 31 of them.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DailyClockSpanGameTests {
	private static final PowerSkillUnlocks.Owner TEST_UNLOCKS =
			PowerSkillUnlocks.register(JojoMod.resLoc("daily_clock_gametest"));
	private static volatile float timeRate = LevelTimeRates.NO_RATE;
	private static boolean rateRegistered;

	private DailyClockSpanGameTests() {}

	private static synchronized void registerRate() {
		if (!rateRegistered) {
			rateRegistered = true;
			LevelTimeRates.register(JojoMod.resLoc("gametest_daily_clock"), (level, channel) ->
					channel == LevelTimeRates.Channel.TIME ? timeRate : LevelTimeRates.NO_RATE);
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = "dailyClockSpan")
	public static void anAcceleratedSpanIsOneDayChangeForTheDailyHooks(GameTestHelper helper) {
		registerRate();
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel level = server.overworld();
		long original = level.getDayTime();
		DailyClockState clock = DailyClockState.of(server);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		try {
			settle(clock, server);
			StandPower stand = grantTimeStopStand(helper, player);
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			HamonData hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow();
			long day = 24_000L;
			long start = 100L * day + 6_000L;
			level.setDayTime(start);
			Hooks hooks = new Hooks(level, stand, power, hamon);
			hooks.tick();
			helper.assertTrue(hooks.stopDay == 100L && hooks.trainingDay == 100L && !DailyClock.isHeld(level),
					"Setup: both hooks count day 100 before any acceleration, got " + hooks);

			// the climb: 31 days at a time rate above 1, from the tick it starts on
			timeRate = 8.0F;
			clock.update(server);
			for (int crossed = 1; crossed <= 31; crossed++) {
				level.setDayTime(start + crossed * day);
				clock.update(server);
				hooks.tick();
				helper.assertTrue(DailyClock.isHeld(level) && DailyClock.day(level) == 100L
								&& hooks.stopDay == 100L && hooks.trainingDay == 100L,
						"A span holds the hooks' day where it began, at day " + (100 + crossed) + ": " + hooks);
			}
			// the cinematic: 25 s at rate 1, then the new universe's dawn
			timeRate = LevelTimeRates.NO_RATE;
			for (int tick = 0; tick < 500; tick++) {
				clock.update(server);
			}
			level.setDayTime(6_000L);
			hooks.tick();
			helper.assertTrue(DailyClock.isHeld(level) && hooks.stopDay == 100L && hooks.trainingDay == 100L,
					"A gap under " + DailyClock.SPAN_GAP_TICKS + " ticks does not end the span: " + hooks);
			// the catch-up, past the old day
			timeRate = 20.0F;
			for (long dayTime = 6_000L; dayTime <= 140L * day + 6_000L; dayTime += 7_919L) {
				level.setDayTime(dayTime);
				clock.update(server);
				hooks.tick();
			}
			helper.assertTrue(hooks.stopChanges == 0 && hooks.trainingChanges == 0,
					"No day change inside the span: " + hooks);
			// back to rate 1: the span ends after the gap, as one day change
			timeRate = LevelTimeRates.NO_RATE;
			for (int tick = 1; tick < DailyClock.SPAN_GAP_TICKS; tick++) {
				clock.update(server);
			}
			hooks.tick();
			helper.assertTrue(DailyClock.isHeld(level) && hooks.stopChanges == 0,
					"The span lasts the whole gap: " + hooks);
			clock.update(server);
			hooks.tick();
			helper.assertTrue(!DailyClock.isHeld(level) && hooks.stopDay == 140L && hooks.trainingDay == 140L
							&& hooks.stopChanges == 1 && hooks.trainingChanges == 1,
					"The whole span, 31 days, a dawn and 40 more, is one day change for each hook: " + hooks);
			level.setDayTime(141L * day + 6_000L);
			clock.update(server);
			hooks.tick();
			helper.assertTrue(hooks.stopDay == 141L && hooks.stopChanges == 2 && hooks.trainingChanges == 2,
					"Outside a span every day counts again: " + hooks);
		}
		finally {
			timeRate = LevelTimeRates.NO_RATE;
			level.setDayTime(original);
			settle(clock, server);
			player.discard();
		}
		helper.succeed();
	}

	// The real ticks never run inside one callback; the gap is counted here.
	private static void settle(DailyClockState clock, MinecraftServer server) {
		for (int tick = 0; tick < DailyClock.SPAN_GAP_TICKS; tick++) {
			clock.update(server);
		}
	}

	private static StandPower grantTimeStopStand(GameTestHelper helper, Player player) {
		StandType standType = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
		helper.assertTrue(standType != null, "Missing The World");
		StandPower power = PowerClass.STAND.attachGet(player);
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(standType)).applied(),
				"Could not grant The World");
		PowerSkillUnlocks.Result unlocked = TEST_UNLOCKS.forceUnlock(power, TimeStopLearning.TIME_STOP);
		helper.assertTrue(unlocked == PowerSkillUnlocks.Result.UNLOCKED
						|| unlocked == PowerSkillUnlocks.Result.ALREADY_UNLOCKED,
				"Could not unlock the time stop: " + unlocked);
		return power;
	}

	/** Both hooks ticked as their powers tick them, and the day each last counted. */
	private static final class Hooks {
		private final ServerLevel level;
		private final StandPower stand;
		private final PlayerPower power;
		private final HamonData hamon;
		long stopDay = Long.MIN_VALUE;
		long trainingDay = Long.MIN_VALUE;
		int stopChanges;
		int trainingChanges;

		Hooks(ServerLevel level, StandPower stand, PlayerPower power, HamonData hamon) {
			this.level = level;
			this.stand = stand;
			this.power = power;
			this.hamon = hamon;
		}

		void tick() {
			stand.getCurTypeData().tick(stand);
			hamon.tick(power);
			long nextStop = stand.getCurTypeData().serializeNBT(level.registryAccess()).getLong("LastTimeStopDay");
			long nextTraining = hamon.serializeNBT(level.registryAccess()).getLong("LastTrainingDay");
			if (stopDay != Long.MIN_VALUE && nextStop != stopDay) {
				stopChanges++;
			}
			if (trainingDay != Long.MIN_VALUE && nextTraining != trainingDay) {
				trainingChanges++;
			}
			stopDay = nextStop;
			trainingDay = nextTraining;
		}

		@Override
		public String toString() {
			return "time stop day " + stopDay + " (" + stopChanges + " changes), training day " + trainingDay + " ("
					+ trainingChanges + " changes)";
		}
	}
}
