package rotp.addons.twoh;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;

/** The vanilla outputs a stack can be unpacked into without another consumed material. */
final class VanillaUnpacking {
    private VanillaUnpacking() {}

    static Map<Item, Map<Item, Integer>> build(MinecraftServer server) {
        var direct = new HashMap<Item, Map<Item, Integer>>();
        for (var holder : server.getRecipeManager().getRecipes()) {
            if (!holder.id().getNamespace().equals("minecraft")) continue;
            var recipe = holder.value();
            if (!(recipe instanceof ShapedRecipe || recipe instanceof ShapelessRecipe || recipe instanceof StonecutterRecipe)) {
                continue;
            }
            var output = recipe.getResultItem(server.registryAccess());
            if (output.getCount() < 2 || !vanilla(output.getItem())) continue;
            var slots = recipe.getIngredients().stream().filter(slot -> !slot.isEmpty()).toList();
            if (slots.size() == 1) {
                for (var stack : slots.getFirst().getItems()) {
                    Item input = stack.getItem();
                    if (input != output.getItem() && vanilla(input) && (input instanceof BlockItem
                            || input == Items.IRON_INGOT && output.is(Items.IRON_NUGGET)
                            || input == Items.GOLD_INGOT && output.is(Items.GOLD_NUGGET))) {
                        add(direct, input, output.getItem(), output.getCount());
                    }
                }
            } else if (output.is(Items.HONEY_BOTTLE) && honeyUnpacking(slots, output.getCount())) {
                add(direct, Items.HONEY_BLOCK, Items.HONEY_BOTTLE, output.getCount());
            }
        }

        var resolved = new HashMap<Item, Map<Item, Integer>>();
        for (Item input : direct.keySet()) {
            var outputs = new HashMap<Item, Integer>();
            expand(input, 1, direct, new HashSet<>(), outputs);
            outputs.remove(input);
            resolved.put(input, Map.copyOf(outputs));
        }
        return Map.copyOf(resolved);
    }

    private static boolean vanilla(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("minecraft");
    }

    private static boolean honeyUnpacking(List<Ingredient> slots, int count) {
        // The reverse recipe returns exactly the empty bottles used to unpack one honey block.
        if (count != 4 || slots.size() != count + 1) return false;
        long bottles = slots.stream().filter(slot -> only(slot, Items.GLASS_BOTTLE)).count();
        return bottles == count && slots.stream().anyMatch(slot -> only(slot, Items.HONEY_BLOCK));
    }

    private static boolean only(Ingredient ingredient, Item item) {
        var stacks = ingredient.getItems();
        return stacks.length == 1 && stacks[0].is(item);
    }

    private static void add(Map<Item, Map<Item, Integer>> direct, Item input, Item output, int count) {
        direct.computeIfAbsent(input, unused -> new HashMap<>()).merge(output, count, Math::max);
    }

    private static void expand(Item input, int count, Map<Item, Map<Item, Integer>> direct, Set<Item> path,
            Map<Item, Integer> outputs) {
        path.add(input);
        for (var entry : direct.getOrDefault(input, Map.of()).entrySet()) {
            Item output = entry.getKey();
            if (path.contains(output)) continue;
            int units = quantity(count, entry.getValue());
            outputs.merge(output, units, Math::max);
            expand(output, units, direct, path, outputs);
        }
        path.remove(input);
    }

    static int quantity(int count, int perInput) {
        return (int) Math.min(Integer.MAX_VALUE, (long) count * perInput);
    }
}
