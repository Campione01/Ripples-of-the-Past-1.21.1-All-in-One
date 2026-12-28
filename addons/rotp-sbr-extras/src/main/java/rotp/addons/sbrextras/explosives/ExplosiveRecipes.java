package rotp.addons.sbrextras.explosives;

import java.util.function.Function;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

final class ExplosiveRecipes {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ExtrasAddon.MOD_ID);
    private static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ShapedRecipe>> SHAPED =
            SERIALIZERS.register("explosives_shaped", () -> new Wrapped<>(RecipeSerializer.SHAPED_RECIPE, Shaped::new));
    private static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ShapelessRecipe>> SHAPELESS =
            SERIALIZERS.register("explosives_shapeless", () -> new Wrapped<>(RecipeSerializer.SHAPELESS_RECIPE, Shapeless::new));

    static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
        ExtrasAddon.newRecipes(Feature.EXPLOSIVES, "explosives_from_tnt", "explosives_from_belt", "kamikaze_belt", "detonator");
    }

    private static boolean available(Level level) {
        FeatureState state = FeatureState.get(level);
        return state != null && state.allowsNew(Feature.EXPLOSIVES);
    }

    // Keep vanilla layout, placement and book semantics on both sides of recipe sync.
    private record Wrapped<T extends CraftingRecipe>(RecipeSerializer<T> vanilla, Function<T, T> wrap)
            implements RecipeSerializer<T> {
        @Override public MapCodec<T> codec() {
            return vanilla.codec().xmap(wrap, Function.identity());
        }

        @Override public StreamCodec<RegistryFriendlyByteBuf, T> streamCodec() {
            return vanilla.streamCodec().map(wrap, Function.identity());
        }
    }

    private static final class Shaped extends ShapedRecipe {
        Shaped(ShapedRecipe recipe) {
            super(recipe.getGroup(), recipe.category(), recipe.pattern,
                    recipe.getResultItem(RegistryAccess.EMPTY), recipe.showNotification());
        }

        @Override public RecipeSerializer<?> getSerializer() { return SHAPED.get(); }

        @Override public boolean matches(CraftingInput input, Level level) {
            return available(level) && super.matches(input, level);
        }
    }

    private static final class Shapeless extends ShapelessRecipe {
        Shapeless(ShapelessRecipe recipe) {
            super(recipe.getGroup(), recipe.category(), recipe.getResultItem(RegistryAccess.EMPTY), recipe.getIngredients());
        }

        @Override public RecipeSerializer<?> getSerializer() { return SHAPELESS.get(); }

        @Override public boolean matches(CraftingInput input, Level level) {
            return available(level) && super.matches(input, level);
        }
    }
}
