package rotp.core.modcompat.jei;

import java.util.List;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.powersystem.standpower.type.StandType;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;

/** The icon of the Stand a recipe asks for, above its arrow, and the Stands' names under the mouse, as in 1.16.5. */
final class JeiStandUserRecipeExtension implements ICraftingCategoryExtension<StandUserShapedRecipe> {
	private static final int ICON_X = 62;
	private static final int ICON_Y = 2;
	private static final int ICON_SIZE = 16;
	private static final long ICON_CYCLE_MS = 1000;

	private long iconTimeMs;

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
		List<StandType> stands = holder.value().getStandTypes();
		if (stands.isEmpty()) {
			return;
		}
		// the clock of JEI's own cycling items, so that they change together; Shift holds the icon, as in 1.16.5
		if (!Screen.hasShiftDown()) {
			iconTimeMs = System.currentTimeMillis();
		}
		StandType stand = stands.get((int) (iconTimeMs / ICON_CYCLE_MS % stands.size()));
		StandSkin skin = StandSkinsLoader.getInstance().getDefaultSkin(stand.getId());
		if (skin != null) {
			skin.getStandIcon().render(graphics.pose(), ICON_X, ICON_Y);
		}
	}

	@Override
	public void getTooltip(ITooltipBuilder tooltip, RecipeHolder<StandUserShapedRecipe> holder, double mouseX, double mouseY) {
		if (mouseX < ICON_X || mouseX >= ICON_X + ICON_SIZE || mouseY < ICON_Y || mouseY >= ICON_Y + ICON_SIZE) {
			return;
		}
		List<StandType> stands = holder.value().getStandTypes();
		if (stands.size() == 1) {
			tooltip.add(Component.translatable("jojo.stand_user_crafting.jei_hint.single", stands.getFirst().name.get()));
		}
		else if (!stands.isEmpty()) {
			tooltip.add(Component.translatable("jojo.stand_user_crafting.jei_hint.multiple"));
			stands.forEach(stand -> tooltip.add(stand.name.get()));
		}

		List<ResourceLocation> missing = holder.value().getMissingStandIds();
		if (!missing.isEmpty()) {
			tooltip.add(Component.translatable("jojo.stand_user_crafting.jei_hint.error"));
			missing.forEach(id -> tooltip.add(Component.literal(id.toString())));
		}
	}
}
