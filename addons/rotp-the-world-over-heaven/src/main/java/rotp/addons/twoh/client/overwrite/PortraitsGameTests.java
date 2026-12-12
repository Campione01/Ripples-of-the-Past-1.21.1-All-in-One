package rotp.addons.twoh.client.overwrite;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PortraitsGameTests {
    private PortraitsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_portraits")
    public static void anEgglessCreatureStillGetsItsPortrait(GameTestHelper helper) {
        helper.assertTrue(Portraits.drawn(false, false, true), "A creature kind without a spawn egg (a maid, an NPC)");
        helper.assertTrue(Portraits.drawn(true, false, false), "A living one this client sees");
        helper.assertTrue(Portraits.drawn(false, true, false), "A kind with a spawn egg");
        helper.assertFalse(Portraits.drawn(false, false, false), "A boat or a minecart keeps its item");
        helper.succeed();
    }
}
