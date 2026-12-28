package rotp.addons.sbrextras.plate;

import java.util.ArrayList;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WoolCarpetBlock;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

/** The recipe book shows the shaped result. The carpets determine its cloth at assembly. */
public final class PlateRecipe extends ShapedRecipe {
    public static final RecipeSerializer<PlateRecipe> SERIALIZER = new RecipeSerializer<>() {
        private final MapCodec<PlateRecipe> codec = ShapedRecipe.Serializer.CODEC
                .xmap(PlateRecipe::new, recipe -> recipe);
        private final StreamCodec<RegistryFriendlyByteBuf, PlateRecipe> stream = ShapedRecipe.Serializer.STREAM_CODEC
                .map(PlateRecipe::new, recipe -> recipe);

        @Override
        public MapCodec<PlateRecipe> codec() {
            return codec;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, PlateRecipe> streamCodec() {
            return stream;
        }
    };

    private PlateRecipe(ShapedRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.pattern, recipe.getResultItem(null), recipe.showNotification());
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        if (!super.matches(input, level)) {
            return false;
        }
        FeatureState state = FeatureState.get(level);
        return state != null && state.allowsNew(Feature.NUMBER_TAGS);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        // The vanilla crafter can reuse a cached match across a live settings change.
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.isSameThread() && !FeatureState.get(server).allowsNew(Feature.NUMBER_TAGS)) {
            return ItemStack.EMPTY;
        }
        ItemStack result = super.assemble(input, registries);
        var colors = new ArrayList<DyeColor>();
        for (ItemStack stack : input.items()) {
            if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof WoolCarpetBlock carpet) {
                colors.add(carpet.getColor());
            }
        }
        if (!colors.isEmpty()) {
            NumberPlate plate = NumberPlate.get(result);
            NumberPlate.set(result, plate.colors(PlateDyeRecipe.mixDyes(colors), plate.base(), plate.text()));
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
