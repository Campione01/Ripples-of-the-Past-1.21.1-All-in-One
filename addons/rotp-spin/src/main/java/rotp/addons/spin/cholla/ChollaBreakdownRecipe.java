package rotp.addons.spin.cholla;

import java.util.function.IntSupplier;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import rotp.addons.spin.config.ChollaHarvestConfig;

public final class ChollaBreakdownRecipe implements CraftingRecipe {
    private final IntSupplier count;

    private ChollaBreakdownRecipe(IntSupplier count) {
        this.count = count;
    }

    private static boolean singleCholla(CraftingInput input) {
        return input.size() == 1 && input.getItem(0).is(ChollaContent.CACTUS.get().asItem());
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return singleCholla(input) && count.getAsInt() > 0;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return singleCholla(input) ? getResultItem(registries) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        int amount = count.getAsInt();
        return amount > 0 ? new ItemStack(ChollaContent.NEEDLE_ITEM.get(), amount) : ItemStack.EMPTY;
    }

    @Override
    public boolean isIncomplete() {
        return count.getAsInt() <= 0;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return NonNullList.of(Ingredient.EMPTY, Ingredient.of(ChollaContent.CACTUS.get()));
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width > 0 && height > 0;
    }

    @Override
    public CraftingBookCategory category() {
        return CraftingBookCategory.MISC;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ChollaContent.BREAKDOWN.get();
    }

    public static final class Serializer implements RecipeSerializer<ChollaBreakdownRecipe> {
        // The common config is local to each side. Send the server's yield with the recipe book.
        private static final MapCodec<ChollaBreakdownRecipe> CODEC =
                MapCodec.unit(new ChollaBreakdownRecipe(() -> ChollaHarvestConfig.BREAKDOWN_NEEDLES.get()));
        private static final StreamCodec<RegistryFriendlyByteBuf, ChollaBreakdownRecipe> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, recipe -> recipe.count.getAsInt(),
                        amount -> new ChollaBreakdownRecipe(() -> amount));

        @Override
        public MapCodec<ChollaBreakdownRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ChollaBreakdownRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
