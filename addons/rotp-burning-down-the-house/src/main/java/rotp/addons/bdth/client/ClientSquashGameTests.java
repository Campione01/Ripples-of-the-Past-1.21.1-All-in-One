package rotp.addons.bdth.client;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.room.GhostTransitions;

@GameTestHolder(BdthAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClientSquashGameTests {
    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID)
    public static void aPauseHoldsTheSqueeze(GameTestHelper helper) {
        ClientSquash.start(1, 0, 1, GhostTransitions.SQUASH_TICKS, true);
        try {
            ClientSquash.State state = ClientSquash.get(1);
            float before = state.thickness(0.5F);
            ClientSquash.tick(true);
            ClientSquash.tick(true);
            helper.assertTrue(ClientSquash.get(1) == state && state.thickness(0.5F) == before,
                    "The squeeze advanced during the pause");
            ClientSquash.tick(false);
            helper.assertTrue(state.thickness(0.5F) < before, "The squeeze did not resume");
        } finally {
            ClientSquash.clear();
        }
        helper.succeed();
    }
}
