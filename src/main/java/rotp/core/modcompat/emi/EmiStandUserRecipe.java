package rotp.core.modcompat.emi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.modcompat.StandRecipeIcon;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * EMI's shaped crafting page with the icon of the Stand above the arrow. It is no {@code EmiCraftingRecipe}: with JEI beside it,
 * EMI's bridge throws every one of those out that has the id of a recipe JEI shows.
 */
final class EmiStandUserRecipe implements EmiRecipe {
	private static final int GRID = 3;
	private static final int SLOT_SIZE = 18;

	private final ResourceLocation id;
	private final StandUserShapedRecipe recipe;
	private final List<EmiIngredient> grid;
	private final EmiStack result;
	private final StandRecipeIcon icon = new StandRecipeIcon();

	EmiStandUserRecipe(ResourceLocation id, StandUserShapedRecipe recipe, ItemStack result) {
		this.id = id;
		this.recipe = recipe;
		this.grid = grid(recipe);
		this.result = EmiStack.of(result);
	}

	/** The nine slots of a crafting table; one row or one column stands in the middle, as on EMI's own pages. */
	private static List<EmiIngredient> grid(StandUserShapedRecipe recipe) {
		List<EmiIngredient> grid = new ArrayList<>(Collections.nCopies(GRID * GRID, EmiStack.EMPTY));
		int left = recipe.getWidth() == 1 ? 1 : 0;
		int top = recipe.getHeight() == 1 ? 1 : 0;
		for (int i = 0; i < recipe.getIngredients().size(); i++) {
			EmiIngredient ingredient = EmiIngredient.of(recipe.getIngredients().get(i));
			for (EmiStack stack : ingredient.getEmiStacks()) {
				ItemStack remainder = stack.getItemStack().getCraftingRemainingItem();
				if (!remainder.isEmpty()) {
					stack.setRemainder(EmiStack.of(remainder));
				}
			}
			grid.set((top + i / recipe.getWidth()) * GRID + left + i % recipe.getWidth(), ingredient);
		}
		return List.copyOf(grid);
	}

	@Override
	public EmiRecipeCategory getCategory() {
		return VanillaEmiRecipeCategories.CRAFTING;
	}

	@Override
	public ResourceLocation getId() {
		return id;
	}

	@Override
	public List<EmiIngredient> getInputs() {
		return grid;
	}

	@Override
	public List<EmiStack> getOutputs() {
		return List.of(result);
	}

	@Override
	public int getDisplayWidth() {
		return 118;
	}

	@Override
	public int getDisplayHeight() {
		return 54;
	}

	@Override
	public void addWidgets(WidgetHolder widgets) {
		widgets.addTexture(EmiTexture.EMPTY_ARROW, 60, 18);
		for (int i = 0; i < grid.size(); i++) {
			widgets.addSlot(grid.get(i), i % GRID * SLOT_SIZE, i / GRID * SLOT_SIZE);
		}
		widgets.addSlot(result, 92, 14).large(true).recipeContext(this);
		widgets.addDrawable(StandRecipeIcon.X, StandRecipeIcon.Y, StandRecipeIcon.SIZE, StandRecipeIcon.SIZE,
				(graphics, mouseX, mouseY, delta) -> icon.draw(graphics, recipe, 0, 0))
				.tooltip((mouseX, mouseY) -> recipe.getStandHint().stream()
						.map(line -> ClientTooltipComponent.create(line.getVisualOrderText())).toList());
	}
}
