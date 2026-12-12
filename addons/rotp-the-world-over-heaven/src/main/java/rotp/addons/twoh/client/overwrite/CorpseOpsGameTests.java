package rotp.addons.twoh.client.overwrite;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CorpseOpsGameTests {
    private CorpseOpsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_corpse_ops")
    public static void corpseRowsStayOffOtherPlayersAndSwitchedOffWrites(GameTestHelper helper) {
        helper.assertTrue(CorpseOps.listed(OwCodes.Group.CORPSE, false, OwModel.T_SELF),
                "The reader's own corpse writes are listed");
        helper.assertFalse(CorpseOps.listed(OwCodes.Group.CORPSE, false, OwModel.T_PLAYER | OwModel.T_LIVING),
                "Another player is never offered a corpse write");
        helper.assertFalse(CorpseOps.listed(OwCodes.Group.CORPSE, true, OwModel.T_LIVING),
                "A corpse write the server has switched off is not listed");
        helper.assertTrue(CorpseOps.listed(OwCodes.Group.VITAL, true, OwModel.T_PLAYER),
                "Other groups keep their own refusal rows");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_corpse_ops")
    public static void aRearrangedPartIsNamedNotShownAsAnId(GameTestHelper helper) {
        helper.assertValueEqual(CorpseOps.part("rotp_d4c:saint_corpse_left_arm"), "left_arm", "the part");
        helper.assertTrue(CorpseOps.part("minecraft:speed") == null, "not a part");
        helper.succeed();
    }
}
