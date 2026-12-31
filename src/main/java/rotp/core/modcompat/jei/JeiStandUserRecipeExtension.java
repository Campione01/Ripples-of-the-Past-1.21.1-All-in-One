package rotp.core.modcompat.jei;

import java.util.List;

import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.modcompat.StandRecipeIcon;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.crafting.RecipeHolder;

/** The icon of the Stand a recipe asks for, above its arrow, and the Stands' names under the mouse, as in 1.16.5. */
final class JeiStandUserRecipeExtension implements ICraftingCategoryExtension<StandUserShapedRecipe> {
	private final StandRecipeIcon icon = new StandRecipeIcon();

	@Override
	public void setRecipe(RecipeHolder<StandUserShapedRecipe> holder, IRecipeLayoutBuilder builder,
			ICraftingGridHelper craftingGridHelper, IFocusGroup focuses) {
		StandUserShapedRecipe recipe = holder.value();
		craftingGridHelper.createAndSetOutputs(builder, List.of(recipe.getResultItem(Minecraft.getInstance().level.registryAccess())));
		craftingGridHelper.createAndSetIngredients(builder, recipe.getIngredients(), recipe.getWidth(), recipe.getHeight());
	}

	@Override
	public int getWidth(RecipeHolder<StandUserShapedRecipe> holder) {
		return holder.value().getWidth();
	}

	@Override
	public int getHeight(RecipeHolder<StandUserShapedRecipe> holder) {
		return holder.value().getHeight();
	}

	@Override
	public void drawInfo(RecipeHolder<StandUserShapedRecipe> holder, int recipeWidth, int recipeHeight, GuiGraphics graphics,
			double mouseX, double mouseY) {
		icon.draw(graphics, holder.value(), StandRecipeIcon.X, StandRecipeIcon.Y);
	}

	@Override
	public void getTooltip(ITooltipBuilder tooltip, RecipeHolder<StandUserShapedRecipe> holder, double mouseX, double mouseY) {
		if (mouseX >= StandRecipeIcon.X && mouseX < StandRecipeIcon.X + StandRecipeIcon.SIZE
				&& mouseY >= StandRecipeIcon.Y && mouseY < StandRecipeIcon.Y + StandRecipeIcon.SIZE) {
			tooltip.addAll(holder.value().getStandHint());
		}
	}
}
