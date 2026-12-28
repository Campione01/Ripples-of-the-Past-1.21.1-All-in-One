package rotp.addons.wired;

import java.util.List;

import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.CommonHooks;
import rotp.core.crafting.StandUserCraftingContext;
import rotp.core.crafting.StandUserShapedRecipe;

final class WiredPlatterRecipe extends StandUserShapedRecipe {
    private final ShapedRecipe shaped;

    private WiredPlatterRecipe(ShapedRecipe shaped) {
        super(shaped, List.of(WiredAddon.id("wired")));
        this.shaped = shaped;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        Player player = StandUserCraftingContext.getPlayer();
        if (player != null) return player.containerMenu instanceof CraftingMenu && super.matches(input, level);

        // ResultSlot re-matches the recipe for ingredient remainders after the menu context has ended.
        Player taking = CommonHooks.getCraftingPlayer();
        if (taking == null || !(taking.containerMenu instanceof CraftingMenu)) return false;
        StandUserCraftingContext.push(taking);
        try {
            return super.matches(input, level);
        } finally {
            StandUserCraftingContext.pop();
        }
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return WiredAddon.PLATTER_RECIPE.get();
    }

    static final class Serializer implements RecipeSerializer<WiredPlatterRecipe> {
        private static final MapCodec<WiredPlatterRecipe> CODEC =
                ShapedRecipe.Serializer.CODEC.xmap(WiredPlatterRecipe::new, recipe -> recipe.shaped);
        private static final StreamCodec<RegistryFriendlyByteBuf, WiredPlatterRecipe> STREAM =
                ShapedRecipe.Serializer.STREAM_CODEC.map(WiredPlatterRecipe::new, recipe -> recipe.shaped);

        @Override public MapCodec<WiredPlatterRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, WiredPlatterRecipe> streamCodec() { return STREAM; }
    }
}
