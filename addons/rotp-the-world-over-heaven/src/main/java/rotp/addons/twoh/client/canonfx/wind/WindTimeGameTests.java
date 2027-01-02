package rotp.addons.twoh.client.canonfx.wind;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.TickCount;

/** A whirlwind's picture on a server below 20 ticks a second, without a client: there until the level's time says it is over. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WindTimeGameTests {
    private static final String WIND = "rotp/addons/twoh/client/canonfx/wind/";
    private static final int CLIENT_TICKS_PER_SECOND = 20;
    /** {lead-in, column}: the whirlwind's and the mini tornado's. */
    private static final int[][] WINDS = {{10, 20}, {0, 30}};

    private WindTimeGameTests() {}

    /** The level's time on the client of a slow server: it runs on by itself and is put right by every time packet. */
    private static final class Level {
        private static final int PACKET_TICKS = 20;
        private static final long FIRST = 5_000;

        private final int pace;
        private int clientTicks;
        private long server = FIRST;
        private long gameTime = FIRST;

        Level(int pace) {
            this.pace = pace;
        }

        void tick() {
            long before = server;
            server = FIRST + ++clientTicks * pace / CLIENT_TICKS_PER_SECOND;
            gameTime = server / PACKET_TICKS > before / PACKET_TICKS ? server : gameTime + 1;
        }
    }

    @GameTest(template = "empty")
    public static void windIsSeenUntilTheLevelsTimeEndsIt(GameTestHelper helper) {
        for (int pace : new int[] {20, 18, 15, 10, 7}) {
            for (int castAt = 1; castAt <= 2 * Level.PACKET_TICKS * CLIENT_TICKS_PER_SECOND / pace; castAt++) {
                for (int[] wind : WINDS) {
                    String when = "At " + pace + " ticks a second, cast at tick " + castAt + ", lead-in " + wind[0] + ": ";
                    var level = new Level(pace);
                    while (level.clientTicks < castAt) {
                        level.tick();
                    }
                    long end = level.gameTime + wind[0] + wind[1];
                    WindTime time = WindTime.cast(level.gameTime, wind[0], wind[1]);
                    int heard = 0;
                    while (level.clientTicks < castAt + 400) {
                        level.tick();
                        long now = level.gameTime;
                        time = time.at(now);
                        if (time.isOver(now)) {
                            break;
                        }
                        if (time.isToBeHeard(now)) {
                            heard++;
                            time = time.afterHeard();
                        }
                        float age = time.age(now, 0.5F);
                        helper.assertTrue(now >= end || age < time.lead()
                                || WindShapes.columnFade(age - time.lead(), time.live()) > 0.0F,
                                when + "nothing is seen at game time " + now + " of " + end);
                    }
                    helper.assertTrue(level.gameTime > end && level.gameTime <= end + 3,
                            when + "the picture is over at game time " + level.gameTime + ", the wind at " + end);
                    helper.assertValueEqual(heard, wind[0] > 0 ? 1 : 0, when + "times it is heard");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void windOfAnotherTimeIsGone(GameTestHelper helper) {
        WindTime time = WindTime.cast(9_000, 10, 20);
        for (long other : new long[] {9_000 - TickCount.SET_BACK_TICKS - 1, 41, 0}) {
            helper.assertTrue(time.at(other).isOver(other), "The wind of game time 9000 goes on at " + other);
        }
        helper.succeed();
    }

    /** The client classes cannot load on this server: what they ask is read from their class files. */
    @GameTest(template = "empty")
    public static void bothLooksAskTheLevelsTime(GameTestHelper helper) {
        for (String look : List.of("WhirlwindFx", "real/RealWhirlwind")) {
            var pool = MiniTornadoGameTests.pool(WIND + look);
            helper.assertTrue(pool != null, look + " is not in the jar");
            helper.assertTrue(pool.members().stream().anyMatch(member -> member.startsWith(WIND + "WindTime.age:"))
                    && pool.members().stream().anyMatch(member -> member.contains(".getGameTime:()J")),
                    look + " does not take a wind's age from the level's game time");
            helper.assertTrue(!pool.classes().contains("rotp/addons/twoh/client/canonfx/FxClock")
                    && pool.members().stream().noneMatch(member -> member.endsWith("RealFxFrame.now:()F")
                            || member.startsWith(WIND + "WindTime.start:")),
                    look + " counts a wind by the clock that does not go back");
        }
        helper.succeed();
    }
}
