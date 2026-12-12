package rotp.addons.twoh.client.overwrite;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.Assignment;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldPickGameTests {
    private WorldPickGameTests() {}

    private static final WorldModel.Order RULE = new WorldModel.Order(3, 0, WorldModel.Scope.UNIVERSE,
            WorldModel.Form.INSCRIBED, 0);

    @GameTest(template = "empty", batch = "twoh_world_pick")
    public static void theHudNamesTheWorldWriteTheHoldCasts(GameTestHelper helper) {
        List<Preset> presets = List.of(new Preset(0, 4, 0, 0, 7), new Preset(1, -1, 0, 0, 90, RULE));
        var pinned = List.of(new Assignment(TargetKind.MARK, 0, Component.literal("Golem"), 2, 5),
                new Assignment(TargetKind.WORLD, -1, Component.literal("World"), -1, 40, RULE));
        helper.assertValueEqual(WorldPick.of(1, 90, presets, List.of()), new WorldPick(RULE, -1, 90),
                "a quick-write holding a world rule");
        helper.assertTrue(WorldPick.of(0, 0, presets, pinned) == null, "a quick-write for a target is no world write");
        helper.assertValueEqual(WorldPick.of(-1, 0, presets, pinned), new WorldPick(RULE, -1, 40),
                "the world rule pinned on the page");
        helper.assertTrue(WorldPick.of(-1, 0, presets, List.of(pinned.getFirst())) == null, "nothing chosen");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_pick")
    public static void aSketchSlotShowsThePriceThePinnedRuleShows(GameTestHelper helper) {
        String problem = sketchSlotPriceProblem();
        helper.assertTrue(problem == null, problem);
        helper.succeed();
    }

    /**
     * A slot reaches the client with -1 for its price, so its chip takes the server's quote from the armed payload's
     * total; null when it shows what the pinned assignment of the same rule shows.
     */
    static String sketchSlotPriceProblem() {
        long quote = 4_800;
        List<Preset> presets = List.of(new Preset(0, -1, 0, -1, -1), new Preset(1, 4, 0, 0, -1),
                new Preset(2, -1, 0, -1, -1, RULE, null));
        var pinned = List.of(new Assignment(TargetKind.WORLD, -1, null, -1, quote, RULE));
        WorldPick slot = WorldPick.of(2, quote, presets, List.of());
        WorldPick direct = WorldPick.of(-1, 0, presets, pinned);
        if (slot == null || !RULE.equals(slot.rule()) || slot.opIndex() != -1) {
            return "the slot's world rule is not picked: " + slot;
        }
        if (slot.cost() <= 0) {
            return "a sketch slot holding a priced world rule shows no price: " + slot.cost();
        }
        if (direct == null || slot.cost() != direct.cost()) {
            return "a slot and a pin of one rule show prices " + slot.cost() + " and " + direct;
        }
        if (WorldPick.of(1, quote, presets, List.of()) != null || WorldPick.of(0, quote, presets, List.of()) != null
                || WorldPick.of(5, quote, presets, List.of()) != null) {
            return "a slot that holds no world rule is a world write";
        }
        return null;
    }
}
