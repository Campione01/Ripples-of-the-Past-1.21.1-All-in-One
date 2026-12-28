package rotp.addons.sbrextras.cigarettes;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

record CigaretteRecipe(ShapelessRecipe recipe) implements CraftingRecipe {
    @Override
    public boolean matches(CraftingInput input, Level level) {
        FeatureState state = FeatureState.get(level);
        return state != null && state.allowsNew(Feature.CIGARETTES) && recipe.matches(input, level);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return recipe.assemble(input, registries);
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return recipe.getResultItem(registries);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return recipe.canCraftInDimensions(width, height);
    }

    @Override
    public CraftingBookCategory category() {
        return recipe.category();
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return recipe.getIngredients();
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return CigarettesFeature.RECIPE.get();
    }

    static final class Serializer implements RecipeSerializer<CigaretteRecipe> {
        @Override
        public MapCodec<CigaretteRecipe> codec() {
            return SHAPELESS_RECIPE.codec().xmap(CigaretteRecipe::new, CigaretteRecipe::recipe);
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, CigaretteRecipe> streamCodec() {
            return SHAPELESS_RECIPE.streamCodec().map(CigaretteRecipe::new, CigaretteRecipe::recipe);
        }
    }
}
