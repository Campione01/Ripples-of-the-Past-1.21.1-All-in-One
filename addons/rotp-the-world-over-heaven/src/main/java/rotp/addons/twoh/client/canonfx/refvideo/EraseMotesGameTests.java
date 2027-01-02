package rotp.addons.twoh.client.canonfx.refvideo;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.TickCount;

/** What hangs in the air after an erased body, without a client: how many, in what colours, when, and one set for a group. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EraseMotesGameTests {
    private static final Vec3 FEET = new Vec3(4.25, 72, -3.75);

    private EraseMotesGameTests() {}

    @GameTest(template = "empty", batch = "twoh_erase_motes")
    public static void sixVioletMotesLingerAfterTheBody(GameTestHelper helper) {
        helper.assertTrue(EraseMotes.glow(9, 8.9).strength() == 0 && EraseMotes.glow(9, 9.5).strength() > 0
                && EraseMotes.glow(9, 26).strength() > 0 && EraseMotes.glow(9, 27).strength() == 0,
                "The motes must linger from age 9 to age 27");
        helper.assertValueEqual(EraseMotes.glow(9, 10).motes().length, 6, "mote count");
        helper.assertTrue(EraseMotes.draws(FEET, 9, 8.9).isEmpty() && EraseMotes.draws(FEET, 9, 27).isEmpty(),
                "The classic motes must show only from age 9 to age 27");
        int seen = 0;
        for (int t = 10; t < 27; t++) {
            for (var draw : EraseMotes.draws(FEET, 9, t)) {
                helper.assertTrue(draw.at().distanceTo(FEET) < 1.6, "A mote left the place of the body at age " + t);
                for (int colour : draw.texels().values()) {
                    helper.assertTrue(colour == EraseMotes.COLOUR || colour == EraseMotes.CORE,
                            "Another colour in the erase's motes: " + Integer.toHexString(colour));
                    seen++;
                }
            }
        }
        helper.assertTrue(seen > 0, "The classic motes draw nothing");
        helper.succeed();
    }

    /** What a slow server's time packet takes off the clock is no other time; a rewind or another world is. */
    @GameTest(template = "empty", batch = "twoh_erase_motes")
    public static void motesStayTheirTimeWhenTheClockIsSetBackALittle(GameTestHelper helper) {
        AABB body = AABB.ofSize(FEET.add(0, 1, 0), 1, 2, 1);
        for (int setBack : new int[] {1, 2, 20, 40}) {
            EraseMotes.clear();
            var count = new TickCount();
            long gameTime = 9_000;
            count.at(gameTime - 300);
            EraseMotes.leave(7, body, count.at(gameTime));
            EraseMotes.tick(count.at(gameTime += 1));
            EraseMotes.tick(count.at(gameTime -= setBack));
            helper.assertValueEqual(EraseMotes.sets().size(), 1, "sets after the clock went back " + setBack);
            EraseMotes.tick(count.at(gameTime += 26));
            helper.assertValueEqual(EraseMotes.sets().size(), 1, "sets at their last tick, " + setBack);
            EraseMotes.tick(count.at(gameTime + 1));
            helper.assertTrue(EraseMotes.sets().isEmpty(), "The motes stay after their end, set back " + setBack);
        }
        for (long other : new long[] {8_900, 41, 0}) {
            EraseMotes.clear();
            var count = new TickCount();
            count.at(8_000);
            EraseMotes.leave(7, body, count.at(9_000));
            EraseMotes.tick(count.at(other));
            helper.assertTrue(EraseMotes.sets().isEmpty(), "The motes of game time 9000 go on at " + other);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_erase_motes")
    public static void bodiesErasedTogetherLeaveOneSet(GameTestHelper helper) {
        EraseMotes.clear();
        AABB body = AABB.ofSize(FEET.add(0, 1, 0), 1, 2, 1);
        EraseMotes.leave(7, body, 100);
        EraseMotes.leave(8, body.move(2, 0, 0), 103);
        helper.assertTrue(EraseMotes.sets().size() == 1 && EraseMotes.sets().getFirst().seed() == 7
                && EraseMotes.sets().getFirst().start() == 100 && EraseMotes.sets().getFirst().feet().equals(FEET.add(1, 0, 0)),
                "Two bodies erased beside each other do not share their motes, or not in their middle");
        EraseMotes.leave(9, body, 104);
        EraseMotes.leave(10, body.move(9, 0, 0), 104);
        helper.assertValueEqual(EraseMotes.sets().size(), 3, "sets after a later and a farther body");
        EraseMotes.tick(127);
        helper.assertValueEqual(EraseMotes.sets().size(), 3, "sets at the first one's last tick");
        EraseMotes.tick(128);
        helper.assertValueEqual(EraseMotes.sets().size(), 2, "sets after it");
        EraseMotes.tick(132);
        helper.assertTrue(EraseMotes.sets().isEmpty(), "Motes stay in the list after their end");
        helper.succeed();
    }
}
