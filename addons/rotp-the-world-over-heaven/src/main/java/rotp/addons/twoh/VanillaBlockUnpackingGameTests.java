package rotp.addons.twoh;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VanillaBlockUnpackingGameTests {
    private static final FileToIdConverter RECIPES = FileToIdConverter.json("recipe");

    private VanillaBlockUnpackingGameTests() {}

    @GameTest(template = "empty", batch = "twoh_vanilla_scarcity")
    public static void vanillaBlockUnpackingCannotUndercutTheOutputs(GameTestHelper helper) throws IOException {
        var player = new TwohMockPlayer(helper);
        var server = player.server;
        var vanilla = server.getResourceManager().listPacks().filter(pack -> pack.packId().equals("vanilla"))
                .findFirst().orElseThrow();
        var recipes = new TreeMap<ResourceLocation, IoSupplier<InputStream>>();
        vanilla.listResources(PackType.SERVER_DATA, "minecraft", "recipe", recipes::put);
        var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var failures = new LinkedHashMap<String, String>();
        int unpacking = 0;
        int cases = 0;
        for (var entry : recipes.entrySet()) {
            ResourceLocation id = RECIPES.fileToId(entry.getKey());
            Recipe<?> recipe;
            try (var reader = new InputStreamReader(entry.getValue().get(), StandardCharsets.UTF_8)) {
                recipe = Recipe.CODEC.parse(ops, JsonParser.parseReader(reader)).getOrThrow();
            }
            var output = recipe.getResultItem(server.registryAccess());
            if (output.isEmpty() || output.getCount() < 2) continue;
            var slots = recipe.getIngredients().stream().filter(slot -> !slot.isEmpty()).toList();
            var inputs = new ArrayList<Item>();
            if (slots.size() == 1) {
                for (var stack : slots.getFirst().getItems()) {
                    Item input = stack.getItem();
                    if (input instanceof BlockItem && BuiltInRegistries.ITEM.getKey(input).getNamespace().equals("minecraft")) {
                        inputs.add(input);
                    }
                }
            } else if (id.equals(ResourceLocation.withDefaultNamespace("honey_bottle"))) {
                // Four empty bottles are returned on the reverse packing recipe.
                helper.assertValueEqual(slots.size(), 5, "Vanilla honey unpacking ingredient slots");
                helper.assertValueEqual(slots.stream().filter(slot -> slot.test(Items.GLASS_BOTTLE.getDefaultInstance())).count(),
                        4L, "Vanilla honey unpacking reusable bottle slots");
                inputs.add(Items.HONEY_BLOCK);
            }
            if (inputs.isEmpty()) continue;
            unpacking++;
            for (Item input : inputs) {
                cases++;
                long packed = price(player, input, 1);
                long loose = price(player, output.getItem(), output.getCount());
                String row = "%s %s -> %sx%d packed=%d loose=%d".formatted(id, BuiltInRegistries.ITEM.getKey(input),
                        BuiltInRegistries.ITEM.getKey(output.getItem()), output.getCount(), packed, loose);
                if (Boolean.getBoolean("rotp.twoh.logUnpackingAudit")) {
                    LogUtils.getLogger().info("TWOH UNPACK {}", row);
                }
                if (packed < loose) failures.put(BuiltInRegistries.ITEM.getKey(input).toString(), row);
            }
        }

        long first = price(player, Items.NETHERITE_BLOCK, 1);
        long looseFirst = price(player, Items.NETHERITE_INGOT, 9);
        ItemCreation.recordCreation(player, Items.NETHERITE_BLOCK, 1);
        long looseNext = price(player, Items.NETHERITE_INGOT, 9);
        long next = price(player, Items.NETHERITE_BLOCK, 1);
        long iron = price(player, Items.IRON_BLOCK, 1);
        long nuggets = price(player, Items.IRON_NUGGET, 81);

        LogUtils.getLogger().info("TWOH unpacking contract: {} recipes, {} inputs, {} underpriced blocks; "
                        + "netherite block/ingots first={}/{}, next={}/{}; iron block/81 nuggets={}/{}",
                unpacking, cases, failures.size(), first, looseFirst, next, looseNext, iron, nuggets);
        helper.assertTrue(unpacking == 141 && cases == 172,
                "Original 1.21.1 block unpacking coverage: recipes=" + unpacking + " ingredient alternatives=" + cases);
        helper.assertTrue(first >= looseFirst, "PACK_NETHERITE_FLOOR: netherite block " + first + " < nine ingots " + looseFirst);
        helper.assertTrue(looseNext > looseFirst && next >= looseNext,
                "PACK_REPEAT_WINDOW: the next block and loose ingots must share the paid nine units");
        helper.assertTrue(iron >= nuggets, "PACK_TRANSITIVE: iron block " + iron + " < 81 nuggets " + nuggets);
        helper.assertTrue(failures.isEmpty(), "PACK_VANILLA_FLOOR: " + List.copyOf(failures.values()).subList(0,
                Math.min(12, failures.size())));
        helper.succeed();
    }

    private static long price(TwohMockPlayer player, Item item, int count) {
        return ItemCreation.price(player, item, count, TwohItemScarcity.value(player.server, item));
    }
}
