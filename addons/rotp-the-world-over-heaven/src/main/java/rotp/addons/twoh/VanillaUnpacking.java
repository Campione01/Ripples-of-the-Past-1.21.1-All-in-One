package rotp.addons.twoh;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.Tags;
import rotp.addons.twoh.overwrite.ScarcityRecipe;

/** The outputs a stack can be unpacked into without another consumed material. */
final class VanillaUnpacking {
    private VanillaUnpacking() {}

    record Metals(Set<Item> ingots, Set<Item> nuggets) {
        static Metals read() {
            var ingots = new HashSet<Item>();
            var nuggets = new HashSet<Item>();
            BuiltInRegistries.ITEM.getTagOrEmpty(Tags.Items.INGOTS).forEach(holder -> ingots.add(holder.value()));
            BuiltInRegistries.ITEM.getTagOrEmpty(Tags.Items.NUGGETS).forEach(holder -> nuggets.add(holder.value()));
            return new Metals(ingots, nuggets);
        }
    }

    static Map<Item, Map<Item, Integer>> build(List<ScarcityRecipe> recipes, Metals metals) {
        var direct = new HashMap<Item, Map<Item, Integer>>();
        for (var recipe : recipes) {
            if (!recipe.ordinary() || recipe.count() < 2) continue;
            var output = recipe.output();
            var slots = recipe.slots();
            if (slots.size() == 1) {
                for (var id : slots.getFirst().items()) {
                    Item input = BuiltInRegistries.ITEM.get(id);
                    if (input != output && (input instanceof BlockItem
                            || metals.ingots().contains(input) && metals.nuggets().contains(output))) {
                        add(direct, input, output, recipe.count());
                    }
                }
            } else if (output == Items.HONEY_BOTTLE && honeyUnpacking(slots, recipe.count())) {
                add(direct, Items.HONEY_BLOCK, Items.HONEY_BOTTLE, recipe.count());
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

    private static boolean honeyUnpacking(List<ScarcityRecipe.Slot> slots, int count) {
        // The reverse recipe returns exactly the empty bottles used to unpack one honey block.
        if (count != 4 || slots.size() != count + 1) return false;
        long bottles = slots.stream().filter(slot -> only(slot, Items.GLASS_BOTTLE)).count();
        return bottles == count && slots.stream().anyMatch(slot -> only(slot, Items.HONEY_BLOCK));
    }

    private static boolean only(ScarcityRecipe.Slot slot, Item item) {
        return slot.single() && slot.items().equals(List.of(BuiltInRegistries.ITEM.getKey(item)));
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
