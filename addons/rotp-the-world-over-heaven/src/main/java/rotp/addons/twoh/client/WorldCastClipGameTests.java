package rotp.addons.twoh.client;

import java.util.Map;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.fx.FxMath;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The pose of a world write lasts exactly as long as he speaks, and its light stands on the ground. The rings of a charge,
 * which a world write does not have, go by the eye that looks and end with it. Pure classes, so they run on the GameTest
 * server.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldCastClipGameTests {
    private static final float STEP = 0.25F;
    private static final float ROUND = WorldCastClip.LOOP_TO - WorldCastClip.LOOP_FROM;

    private WorldCastClipGameTests() {}

    @GameTest(template = "empty", batch = "twohCastClips")
    public static void aWorldWritesPoseRunsThroughHisLineWithoutAJump(GameTestHelper helper) {
        for (int ticks : new int[] {41, 57, 34, 20}) {
            float at = WorldCastClip.speaking(0, ticks);
            helper.assertTrue(at == 0, "A line of " + ticks + " ticks must start the pose at its beginning: " + at);
            for (float age = STEP; age <= ticks; age += STEP) {
                float next = WorldCastClip.speaking(age, ticks);
                float moved = next < at ? next - at + ROUND : next - at;
                helper.assertTrue(moved > 0 && moved < STEP * 2, "The pose jumps " + age + " ticks into a line of " + ticks
                        + ": " + at + " to " + next);
                at = next;
            }
            float seam = Math.abs(at - WorldCastClip.LOOP_FROM);
            helper.assertTrue(Math.min(seam, Math.abs(at - WorldCastClip.LOOP_TO)) < 0.01F,
                    "A line of " + ticks + " ticks must end where the pose lets go: " + at);
            helper.assertTrue(WorldCastClip.speaking(ticks + 20, ticks) == at, "Until the world has changed the pose is held");
            helper.assertTrue(WorldCastClip.speaking(ticks + WorldCastClip.LATE_TICKS + 1, ticks) < 0,
                    "A pose whose end was never told must end by itself");
        }
        helper.assertTrue(WorldCastClip.written(0) == WorldCastClip.LOOP_TO && WorldCastClip.written(15) > WorldCastClip.LOOP_TO
                && WorldCastClip.written(WorldCastClip.END - WorldCastClip.LOOP_TO) < 0, "The pose must let go once and be over");
        helper.succeed();
    }

    /** The rings of a spoken write are seen from near the target, wherever he who speaks is, and not from far away. */
    @GameTest(template = "empty", batch = "twohCastClips")
    public static void theRingsAreSeenByWhoeverIsAtThePlace(GameTestHelper helper) {
        var place = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        var beside = place.add(4, 1, 0);
        var away = place.add(60, 1, 0);
        var caster = EntityType.PIG.create(helper.getLevel());
        caster.setPos(away);
        helper.assertTrue(FxMath.ringsInSight(true, beside, caster, place) && FxMath.ringsInSight(true, beside, null, place),
                "Who stands at the target does not see its rings, for he who speaks is far away");
        caster.setPos(place);
        helper.assertFalse(FxMath.ringsInSight(true, away, caster, place), "The rings are drawn for an eye far away from them");
        helper.assertTrue(FxMath.ringsInSight(false, away, caster, place) && !FxMath.ringsInSight(false, beside, null, place),
                "Over Heaven's rings go by him who charges it");
        helper.succeed();
    }

    /** He who dies or leaves in the middle is never told the end; back again, he must not find the rings still there. */
    @GameTest(template = "empty", batch = "twohCastClips")
    public static void ringsWhoseEndWasNeverToldAreDropped(GameTestHelper helper) {
        for (int left : new int[] {57, 41, 6}) {
            int last = left + (int) WorldCastClip.LATE_TICKS;
            helper.assertTrue(!FxMath.ringsLost(0, true, left) && !FxMath.ringsLost(last, true, left)
                    && FxMath.ringsLost(last + 1, true, left), "Rings with " + left + " ticks to go must be gone with his pose");
        }
        helper.assertTrue(!FxMath.ringsLost(1_200, false, 20) && FxMath.ringsLost(1_201, false, 20),
                "Over Heaven is held as long as its key is");
        helper.assertTrue(FxMath.ringsLost(-41, true, 41) && FxMath.ringsLost(-41, false, 20), "Rings from another time stayed");
        helper.succeed();
    }

    /** The block of a world write is the one he stands in or the one he aimed at; its light stands on the ground there. */
    @GameTest(template = "empty", batch = "twohCastClips")
    public static void theLightStandsOnTopOfThePlace(GameTestHelper helper) {
        var place = new BlockPos(1, 1, 1);
        Map.of(Blocks.AIR, 0F, Blocks.STONE_SLAB, 0.5F, Blocks.FARMLAND, 15F / 16, Blocks.WATER, 8F / 9, Blocks.STONE, 1F)
                .forEach((block, height) -> {
                    helper.setBlock(place, block);
                    double ground = FxMath.ground(helper.getLevel(), helper.absolutePos(place));
                    helper.assertTrue(Math.abs(ground - height) < 1e-4, "The ground lies at " + ground + " in " + block);
                });
        helper.setBlock(place, Blocks.AIR);
        helper.succeed();
    }
}
