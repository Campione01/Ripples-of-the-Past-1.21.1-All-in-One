package rotp.addons.twoh.client.overwrite.fx;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.client.soul.SoulDescentStyles;
import rotp.core.api.soul.SoulDescent;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The revive as a soul descent on the client side (owner, 2026-12-17): its look follows the realistic setting, and the
 * drops wait where they lay until the body has landed, then fly back to it along their arcs.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReviveDescentGameTests {
    private ReviveDescentGameTests() {}

    @GameTest(template = "empty", batch = "twoh_revive_fx")
    public static void reviveDescentLookFollowsTheRealisticSetting(GameTestHelper helper) {
        helper.assertTrue(ReviveDescentStyle.style(true) == SoulDescentStyles.Style.REALISTIC,
                "The realistic setting (the default) did not ask for the realistic descent");
        helper.assertTrue(ReviveDescentStyle.style(false) == SoulDescentStyles.Style.PIXEL,
                "The pixel setting did not ask for the pixel descent");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_revive_fx")
    public static void reviveDropsFlyOnlyOnceTheBodyHasLanded(GameTestHelper helper) {
        int land = SoulDescent.DEFAULT_TICKS;
        for (long age = 0; age < land; age++) {
            helper.assertTrue(!ReviveFx.dropsSetOut(age, true, true, true),
                    "The drops set out at tick " + age + " while the soul was still coming down");
        }
        helper.assertTrue(ReviveFx.dropsSetOut(land, true, true, false), "The drops did not set out at the landing");
        helper.assertTrue(!ReviveFx.dropsSetOut(ReviveFx.DESCENT_GRACE - 1, true, false, false)
                && ReviveFx.dropsSetOut(ReviveFx.DESCENT_GRACE, true, false, false),
                "A body not coming down must take its drops after the grace, not before");
        helper.assertTrue(!ReviveFx.dropsSetOut(land - 1, false, false, false)
                && ReviveFx.dropsSetOut(land, false, false, false),
                "Drops of a body this client never found must set out when a default descent lands");
        helper.assertTrue(ReviveFx.dropsSetOut(SoulDescent.MAX_TICKS + ReviveFx.DESCENT_GRACE, true, true, true),
                "The drops waited past the longest descent");

        Vec3 from = new Vec3(3, 64, -2);
        Vec3 to = new Vec3(0, 65, 0);
        Vec3 top = ReviveFx.arc(from, to, 0.5F);
        helper.assertTrue(ReviveFx.arc(from, to, 0F).equals(from) && ReviveFx.arc(from, to, 1F).distanceTo(to) < 1.0e-9
                && Math.abs(top.y - (from.y + to.y) / 2 - 1.6) < 1.0e-9,
                "A drop's way back is not an arc 1.6 blocks high from where it lay to the chest");
        helper.succeed();
    }
}
