package rotp.addons.spin.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import rotp.addons.spin.SpinAddon;

public final class SteelBallDyeRecipe extends CustomRecipe {
    public SteelBallDyeRecipe(CraftingBookCategory category) {
        super(category);
    }

    public static void dye(ItemStack balls, DyeItem dye) {
        int rgb = dye.getDyeColor().getTextureDiffuseColor() & 0xFFFFFF;
        balls.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb, true));
    }

    public static int color(ItemStack balls) {
        DyedItemColor dye = balls.get(DataComponents.DYED_COLOR);
        return dye == null ? -1 : dye.rgb() & 0xFFFFFF;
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
        ItemStack ball = ingredients.ball().copyWithCount(1);
        dye(ball, ingredients.dye());
        return ball;
    }

    private static Ingredients read(CraftingInput input) {
        ItemStack ball = ItemStack.EMPTY;
        DyeItem dye = null;
        for (ItemStack stack : input.items()) {
            if (stack.isEmpty()) {
                continue;
            }
            if (ball.isEmpty() && stack.is(SpinAddon.STEEL_BALL.get())) {
                ball = stack;
            }
            else if (dye == null && stack.getItem() instanceof DyeItem color) {
                dye = color;
            }
            else {
                return null;
            }
        }
        return ball.isEmpty() || dye == null ? null : new Ingredients(ball, dye);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SpinAddon.STEEL_BALL_DYE.get();
    }

    private record Ingredients(ItemStack ball, DyeItem dye) {}
}
