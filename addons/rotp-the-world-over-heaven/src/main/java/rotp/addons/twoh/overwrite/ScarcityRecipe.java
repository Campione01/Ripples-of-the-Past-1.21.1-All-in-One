package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;

/**
 * What the scarcity table needs of a recipe.
 *
 * @param count how many of {@code output} it makes, at least 1
 * @param ordinary whether it is the crafting or cutting that can take a thing apart
 * @param consumes whether it names any ingredient at all
 * @param slots the slots that are used; empty when they cannot be read
 */
public record ScarcityRecipe(ResourceLocation id, Item output, int count, boolean ordinary, boolean consumes, List<Slot> slots) {

    /**
     * @param items the different items that fit; equal tags share one list
     * @param single whether only one stack fits, components counted
     */
    public record Slot(List<ResourceLocation> items, boolean single) {}

    /** A recipe as it was read, with the game's own ingredients not looked up yet. */
    public record Unresolved(ScarcityRecipe recipe, List<Named> named) {}

    /** A plain item, or a slot already expanded against this reload's tags and custom ingredients. */
    private record Named(Item item, Slot slot) {}

    /** Both steps at once, on the server thread. */
    public static List<ScarcityRecipe> of(Collection<RecipeHolder<?>> recipes, HolderLookup.Provider registries,
            Consumer<Supplier<String>> reportError) {
        return resolve(read(recipes, registries, reportError));
    }

    /** Server thread: this runs the code of other mods, which may keep what it finds. */
    public static List<Unresolved> read(Collection<RecipeHolder<?>> recipes, HolderLookup.Provider registries,
            Consumer<Supplier<String>> reportError) {
        return read(recipes, registries, reportError, Runnable::run);
    }

    public static List<Unresolved> read(Collection<RecipeHolder<?>> recipes, HolderLookup.Provider registries,
            Consumer<Supplier<String>> reportError, Consumer<Runnable> steps) {
        var read = new ArrayList<Unresolved>(recipes.size());
        var tags = new HashMap<TagKey<Item>, Slot>();
        recipes.forEach(holder -> steps.accept(() -> {
            var recipe = holder.value();
            ItemStack result;
            List<Ingredient> ingredients;
            boolean consumes;
            try {
                result = recipe.getResultItem(registries);
                if (result.isEmpty()) return;
                ingredients = recipe.getIngredients();
                consumes = !ingredients.isEmpty();
            } catch (RuntimeException problem) {
                reportError.accept(() -> "Cannot read recipe " + holder.id() + ": " + problem.getMessage());
                return;
            }
            var named = new ArrayList<Named>(ingredients.size());
            try {
                for (var ingredient : ingredients) {
                    if (ingredient.isEmpty()) continue;
                    if (ingredient.isCustom()) {
                        named.add(new Named(null, slot(Arrays.stream(ingredient.getItems()))));
                        continue;
                    }
                    var values = ingredient.getValues();
                    if (values.length == 1 && values[0] instanceof Ingredient.ItemValue item && !item.item().isEmpty()) {
                        named.add(new Named(item.item().getItem(), null));
                    } else if (values.length == 1 && values[0] instanceof Ingredient.TagValue tag) {
                        named.add(new Named(null, tags.computeIfAbsent(tag.tag(), key -> slot(tag.getItems().stream()))));
                    } else {
                        named.add(new Named(null, slot(Arrays.stream(values).flatMap(value -> value.getItems().stream()))));
                    }
                }
            } catch (RuntimeException problem) {
                reportError.accept(() -> "Cannot read ingredients for " + holder.id() + ": " + problem.getMessage());
                named.clear();
            }
            boolean ordinary = recipe instanceof ShapedRecipe || recipe instanceof ShapelessRecipe || recipe instanceof StonecutterRecipe;
            read.add(new Unresolved(new ScarcityRecipe(holder.id(), result.getItem(), result.getCount(), ordinary, consumes, List.of()), named));
        }));
        return read;
    }

    /** Any thread, including while the server binds new tags. By id. */
    public static List<ScarcityRecipe> resolve(List<Unresolved> recipes) {
        var known = new java.util.IdentityHashMap<Item, Slot>();
        return recipes.stream().map(read -> read.recipe().withSlots(read.named().stream()
                        .map(slot -> slot.slot() != null ? slot.slot() : known.computeIfAbsent(slot.item(),
                                item -> new Slot(List.of(BuiltInRegistries.ITEM.getKey(item)), true))).toList()))
                .sorted(Comparator.comparing(ScarcityRecipe::id, ResourceLocation::compareNamespaced)).toList();
    }

    /** The block items that some recipe makes out of anything. */
    static Set<Item> craftedBlocks(List<ScarcityRecipe> recipes) {
        return recipes.stream().filter(recipe -> recipe.consumes() && recipe.output() instanceof BlockItem)
                .map(ScarcityRecipe::output).collect(Collectors.toSet());
    }

    private ScarcityRecipe withSlots(List<Slot> slots) {
        return new ScarcityRecipe(id, output, count, ordinary, consumes, slots);
    }

    private static Slot slot(Stream<ItemStack> stacks) {
        // The same set Ingredient.getItems makes.
        var different = stacks.collect(Collectors.toCollection(ItemStackLinkedSet::createTypeAndComponentsSet));
        return new Slot(different.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::getItem)
                .map(BuiltInRegistries.ITEM::getKey).distinct().toList(), different.size() == 1);
    }
}
