package rotp.core.modcompat.emi;

import java.util.HashSet;
import java.util.Set;

import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.modcompat.ViewerItemKinds;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.Comparison;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;

/** Found and made by EMI alone, by its annotation: nothing else may name a class of this package, or it would load without EMI. */
@EmiEntrypoint
public final class EmiJojoPlugin implements EmiPlugin {

	@Override
	public void register(EmiRegistry registry) {
		Set<ResourceLocation> ours = new HashSet<>();
		for (RecipeHolder<CraftingRecipe> holder : registry.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
			if (holder.value() instanceof StandUserShapedRecipe recipe) {
				ItemStack result = recipe.getResultItem(Minecraft.getInstance().level.registryAccess());
				if (!result.isEmpty()) {
					registry.addRecipe(new EmiStandUserRecipe(holder.id(), recipe, result));
					ours.add(holder.id());
				}
			}
		}
		// EMI's own page of the same recipe, and the one its bridge makes of JEI's: neither shows the Stand
		registry.removeRecipes(page -> !(page instanceof EmiStandUserRecipe) && ours.contains(page.getId()));

		// EMI lists every kind the creative tabs hold by itself; this is for its recipe look-ups, and for the blank ones
		Comparison byKind = Comparison.compareData(stack -> ViewerItemKinds.textOf(stack.getItemStack()));
		ViewerItemKinds.items().forEach(item -> registry.setDefaultComparison((Object) item, byKind));
		registry.removeEmiStacks(stack -> ViewerItemKinds.isBlank(stack.getItemStack()));
	}
}
