package rotp.core.gametest;

import org.joml.Vector3f;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.client.entityanim.action.ActionAnimationTiming;
import rotp.core.client.entityanim.barrage.AfterimageRule;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandActionVisualTimingGameTests {

	private StandActionVisualTimingGameTests() {}

	@GameTest(template = "empty")
	public static void zeroWindupUsesTheFirstFortyMillisecondsOfPerform(GameTestHelper helper) {
		int windup = StandStatFormulas.getLightAttackWindup(24, 0, 0, false, 0).ticks();
		helper.assertTrue(windup == 0, "A max-speed combo still enters PERFORM with zero windup ticks");
		near(helper, ActionAnimationTiming.skippedWindupBlend(ActionPhase.PERFORM, 0), 0, "start at the previous pose");
		near(helper, ActionAnimationTiming.skippedWindupBlend(ActionPhase.PERFORM, 0.4F), 0.5F, "blend halfway at 20 ms");
		near(helper, ActionAnimationTiming.skippedWindupBlend(ActionPhase.PERFORM, 0.8F), 1, "show the strike at 40 ms");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void cappedPlaybackKeepsTheImpactAndRecoveryClock(GameTestHelper helper) {
		int performTicks = StandStatFormulas.getLightAttackRecovery(23, 0);
		int recoveryTicks = 4 * performTicks;
		helper.assertTrue(performTicks == 1 && recoveryTicks == 4, "The gameplay clock stays at one strike and four recovery ticks");
		near(helper, ActionAnimationTiming.fitPhase(ActionPhase.WINDUP, 0, 0.1667F, 1, 0), 0.0667F, "2x windup starts at its tail");
		near(helper, ActionAnimationTiming.fitPhase(ActionPhase.WINDUP, 0, 0.1667F, 1, 1), 0.1667F, "windup still reaches the impact");
		near(helper, ActionAnimationTiming.fitPhase(ActionPhase.PERFORM, 0.1F, 0.3F, performTicks, 1), 0.2F, "2x strike cap");
		near(helper, ActionAnimationTiming.fitPhase(ActionPhase.PERFORM, 0.1667F, 0.2333F, performTicks, 1), 0.2333F, "uncompressed strike reaches its last key");
		near(helper, ActionAnimationTiming.fitPhase(ActionPhase.RECOVERY, 0.2333F, 0.85F, recoveryTicks, 1), 0.6833F, "2.25x recovery cap");
		near(helper, ActionAnimationTiming.recoveryIdleBlend(0.6167F, recoveryTicks, 0.75F), 0, "recovery is still visible before the fade");
		near(helper, ActionAnimationTiming.recoveryIdleBlend(0.6167F, recoveryTicks, 1), 1, "reach idle at the end of recovery");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void cutWindupStartsWhereThePreviousPunchLeftTheBones(GameTestHelper helper) {
		// Star Platinum's 0.1667 s windups and its punch4's 0.2333 s, at attack speed 20 (1 windup tick) and 16 (2)
		near(helper, ActionAnimationTiming.cutWindupShare(0.1667F, 1, 0), 1, "a cut windup's first frame carries the whole offset");
		near(helper, ActionAnimationTiming.cutWindupShare(0.1667F, 1, 0.5F), 0.5F, "half of it halfway through the tick");
		near(helper, ActionAnimationTiming.cutWindupShare(0.1667F, 1, 1), 0, "the impact is the clip's own");
		near(helper, ActionAnimationTiming.cutWindupShare(0.1667F, 2, 0), 0, "two ticks show punch1-3's windups whole");
		near(helper, ActionAnimationTiming.cutWindupShare(0.2333F, 2, 0), 1, "but cut punch4's");
		near(helper, ActionAnimationTiming.cutWindupShare(0.1667F, 4, 0), 0, "speed 8 shows every windup whole");
		// the first frame: the tail's first pose plus the previous pose's difference from it is the previous pose
		Vector3f drawn = new Vector3f(0.2F, 0.5F, -3F);
		ActionAnimationTiming.addDifference(drawn, new Vector3f(1.6F, 0.5F, 3F), new Vector3f(0.2F, 0.5F, -3F), 1, true);
		near(helper, drawn.x, 1.6F, "the arm starts where the previous punch left it");
		near(helper, drawn.y, 0.5F, "an axis both share stays");
		near(helper, drawn.z, -3F + (6F - 2F * (float) Math.PI), "an angle goes the short way round");
		Vector3f moved = new Vector3f(1F, 0, 0);
		ActionAnimationTiming.addDifference(moved, new Vector3f(4F, 0, 0), new Vector3f(2F, 0, 0), 0.25F, false);
		near(helper, moved.x, 1.5F, "a quarter of a position's difference is left a quarter of the way out");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void barrageAfterimagesCapWithoutReducingHits(GameTestHelper helper) {
		int hits = StandStatFormulas.getBarrageHitsPerSecond(23);
		helper.assertTrue(hits == 164, "Barrage cadence is still 164 hits per second at speed 23");
		helper.assertTrue(AfterimageRule.visualSwingsPerSecond(hits) == 120, "The visual rate alone stops at 120 swings per second");
		helper.assertTrue(AfterimageRule.visualSwingsPerSecond(100) == 100, "A barrage below the visual cap keeps its rate");
		helper.assertTrue(StandStatFormulas.getHeavyAttackWindup(32, 0) == 0
				&& StandStatFormulas.getHeavyAttackRecovery(32, 0) == 0
				&& StandStatFormulas.getBarrageRecovery(32) == 0, "Fast gameplay phases keep their zero-tick lengths");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void barrageWindupRunsOnTheVisualClock(GameTestHelper helper) {
		near(helper, ActionAnimationTiming.loopPhase(0, 1, 0.25F, 2.25F, 0.25F, true), 0,
				"The visual windup starts on the first PERFORM frame");
		near(helper, ActionAnimationTiming.loopPhase(2, 1, 0.25F, 2.25F, 0.25F, true), 0.2F,
				"Tick two is still in windup at 2x");
		near(helper, ActionAnimationTiming.loopPhase(2.5F, 1, 0.25F, 2.25F, 0.25F, true), 0.25F,
				"The last windup frame meets the first loop pose");
		near(helper, ActionAnimationTiming.loopPhase(42.5F, 1, 0.25F, 2.25F, 0.25F, true), 0.25F,
				"The loop returns to its start without replaying windup");
		helper.succeed();
	}

	private static void near(GameTestHelper helper, float actual, float expected, String message) {
		helper.assertTrue(Math.abs(actual - expected) < 0.0001F, message + ": expected " + expected + ", got " + actual);
	}
}
