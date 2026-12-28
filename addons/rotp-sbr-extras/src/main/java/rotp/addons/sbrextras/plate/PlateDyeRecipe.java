package rotp.addons.sbrextras.plate;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;

/** Recoloring a plate is maintenance, independent of the supply of new plates. */
public final class PlateDyeRecipe extends CustomRecipe {
    public static final RecipeSerializer<PlateDyeRecipe> SERIALIZER =
            new SimpleCraftingRecipeSerializer<>(PlateDyeRecipe::new);

    private PlateDyeRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return read(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        Ingredients ingredients = read(input);
        if (ingredients == null) {
            return ItemStack.EMPTY;
        }
        ItemStack result = ingredients.plate().copyWithCount(1);
        NumberPlate plate = NumberPlate.get(result);
        int color = mixDyes(ingredients.dyes());
        if (ingredients.selector().is(Items.PAPER)) {
            NumberPlate.set(result, plate.colors(plate.cloth(), color, plate.text()));
        } else if (ingredients.selector().is(Items.FEATHER)) {
            NumberPlate.set(result, plate.colors(plate.cloth(), plate.base(), color));
        } else {
            NumberPlate.set(result, plate.colors(color, plate.base(), plate.text()));
        }
        return result;
    }

    private record Ingredients(ItemStack plate, ItemStack selector, List<DyeColor> dyes) {}

    private static Ingredients read(CraftingInput input) {
        ItemStack plate = ItemStack.EMPTY;
        ItemStack selector = ItemStack.EMPTY;
        var dyes = new ArrayList<DyeColor>();
        for (ItemStack stack : input.items()) {
            if (stack.isEmpty()) {
                continue;
            }
            if (plate.isEmpty() && stack.is(PlateFeature.ITEM.get())) {
                plate = stack;
            } else if (selector.isEmpty() && (stack.is(Items.PAPER) || stack.is(Items.FEATHER))) {
                selector = stack;
            } else if (stack.getItem() instanceof DyeItem dye) {
                dyes.add(dye.getDyeColor());
            } else {
                return null;
            }
        }
        return plate.isEmpty() || dyes.isEmpty() ? null : new Ingredients(plate, selector, dyes);
    }

    /** Average each channel first, then restore the average peak brightness of the occupied slots. */
    static int mixDyes(List<DyeColor> colors) {
        int red = 0;
        int green = 0;
        int blue = 0;
        int brightness = 0;
        for (DyeColor color : colors) {
            int rgb = NumberPlate.color(color);
            int r = rgb >> 16 & 255;
            int g = rgb >> 8 & 255;
            int b = rgb & 255;
            red += r;
            green += g;
            blue += b;
            brightness += Math.max(r, Math.max(g, b));
        }
        red /= colors.size();
        green /= colors.size();
        blue /= colors.size();
        int peak = Math.max(1, Math.max(red, Math.max(green, blue)));
        float scale = (float) brightness / colors.size() / peak;
        return (int) (red * scale) << 16 | (int) (green * scale) << 8 | (int) (blue * scale);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
