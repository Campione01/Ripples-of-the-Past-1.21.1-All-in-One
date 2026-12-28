package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwModel.Charge;
import rotp.addons.twoh.client.overwrite.OwModel.ExternalPreset;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.core.api.overwrite.WriteRequest;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldPickGameTests {
    private WorldPickGameTests() {}

    private static final WorldModel.Order RULE = new WorldModel.Order(3, 0, WorldModel.Scope.UNIVERSE,
            WorldModel.Form.INSCRIBED, 0);

    /** A slot reaches the client without its price, so its chip takes the server's quote from the armed total. */
    @GameTest(template = "empty", batch = "twoh_world_pick")
    public static void theHudNamesAndPricesTheWorldRuleATapWrites(GameTestHelper helper) {
        long quote = 4_800;
        List<Preset> presets = List.of(new Preset(0, -1, 0, -1), new Preset(1, 4, 0, 0),
                new Preset(2, -1, 0, -1, RULE, null));
        helper.assertValueEqual(WorldPick.of(2, quote, presets), new WorldPick(RULE, quote),
                "a quick-write holding a world rule");
        for (int slot : new int[] {-1, 0, 1, 5}) {
            helper.assertTrue(WorldPick.of(slot, quote, presets) == null, "Slot " + slot + " holds no world rule");
        }
        helper.succeed();
    }

    /** An add-on's area is written by the same tap, and paid as a rule is. */
    @GameTest(template = "empty", batch = "twoh_world_pick")
    public static void theHudPricesTheAreaATapWrites(GameTestHelper helper) {
        long quote = 900;
        List<Preset> presets = List.of(area(2, TargetMode.WORLD), area(3, TargetMode.CROSSHAIR));
        helper.assertTrue(new WorldPick(null, quote).equals(WorldPick.of(2, quote, presets)),
                "The price of the area a tap writes is unknown: " + WorldPick.of(2, quote, presets));
        helper.assertTrue(WorldPick.of(3, quote, presets) == null, "What he aims at has its price at the crosshair");
        helper.succeed();
    }

    private static Preset area(int slot, TargetMode mode) {
        return new Preset(slot, 7, 0, 0, null, null, new ExternalPreset(TheWorldOverHeavenAddon.id("ground"), mode,
                new WriteRequest.Parameters(0, "", "", false, Map.of())));
    }

    /** He knows what he has just ordered and what it costs; only the bar under the crosshair fills. */
    @GameTest(template = "empty", batch = "twoh_world_pick")
    public static void noLineTellsHimWhatHeSpeaks(GameTestHelper helper) {
        var spoken = new Charge(false, 1, 4_800, 41, 0, true, Component.literal("Ground sense"), OwCodes.Group.TIME, 0, false);
        helper.assertTrue(OwHudState.chargeLine(spoken) == null, "He is told again what he has just ordered");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_pick")
    public static void d17AWorldRuleTellsHowManySoulsAreMissing(GameTestHelper helper) {
        var quote = new WorldPricing.Quote(4_800, 2.5);
        helper.assertTrue(quote.missing(4_800) == 0 && quote.missing(9_000) == 0 && quote.missing(4_799) == 1
                && quote.missing(0) == 4_800, "The page must know what is missing for a world rule");
        helper.assertTrue(WorldPricing.Quote.UNKNOWN.missing(0) == 0, "A price the page does not know locks the rule");
        helper.succeed();
    }
}
