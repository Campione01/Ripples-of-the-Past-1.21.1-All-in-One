package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteScarcityLayerGameTests {
    private OverwriteScarcityLayerGameTests() {}

    @GameTest(template = "empty")
    public static void o21ExactOverrideBeatsOreAndOreBeatsDirectLoot(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var diamond = ResourceLocation.withDefaultNamespace("diamond");
        var stick = ResourceLocation.withDefaultNamespace("stick");
        var feather = ResourceLocation.withDefaultNamespace("feather");
        var sources = new OverwriteScarcity.Sources(Map.of(), Map.of(diamond, 2.0, stick, 10.0),
                Map.of(diamond, 4.0, stick, 3.0, feather, 50.0));
        var snapshot = OverwriteScarcity.build(server.getResourceManager(), List.of(), server.registryAccess(),
                OverwriteTuning.DEFAULT, Set.of(), sources, error -> {});
        helper.assertValueEqual(snapshot.item(Items.DIAMOND), new OverwriteScarcity.Value(40, OverwriteScarcity.Layer.OVERRIDE),
                "An exact override outranks both estimates");
        helper.assertValueEqual(snapshot.item(Items.STICK), new OverwriteScarcity.Value(10, OverwriteScarcity.Layer.WORLDGEN),
                "Ore estimates outrank direct loot even when loot has a lower number");
        helper.assertValueEqual(snapshot.item(Items.FEATHER), new OverwriteScarcity.Value(50, OverwriteScarcity.Layer.LOOT),
                "Readable loot provides the value before the intrinsic fallback");
        helper.succeed();
    }
}
