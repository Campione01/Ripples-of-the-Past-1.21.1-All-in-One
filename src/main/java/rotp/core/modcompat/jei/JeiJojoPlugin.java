package rotp.core.modcompat.jei;

import java.util.List;
import java.util.Objects;

import rotp.core.core.JojoMod;
import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.modcompat.ViewerItemKinds;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Found and made by JEI alone, by its annotation: nothing else may name a class of this package, or it would load without JEI. */
@JeiPlugin
public final class JeiJojoPlugin implements IModPlugin {
	private static final ResourceLocation ID = JojoMod.resLoc("general");

	@Override
	public ResourceLocation getPluginUid() {
		return ID;
	}

	@Override
	public void registerItemSubtypes(ISubtypeRegistration registration) {
		Kinds kinds = new Kinds();
		ViewerItemKinds.items().forEach(item -> registration.registerSubtypeInterpreter(item, kinds));
	}

	@Override
	public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
		registration.getCraftingCategory().addExtension(StandUserShapedRecipe.class, new JeiStandUserRecipeExtension());
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		IIngredientManager ingredients = runtime.getIngredientManager();
		List<ItemStack> blank = ingredients.getAllIngredients(VanillaTypes.ITEM_STACK).stream().filter(ViewerItemKinds::isBlank).toList();
		if (!blank.isEmpty()) {
			ingredients.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, blank);
		}
	}

	private static final class Kinds implements ISubtypeInterpreter<ItemStack> {
		// a blank one has a kind too: JEI would remember it as removed by its item alone, and take every other of that item for hidden
		@Override
		public Object getSubtypeData(ItemStack stack, UidContext context) {
			return Objects.requireNonNullElse(ViewerItemKinds.kindOf(stack), "");
		}

		/** Old JEI bookmarks and EMI's bridge, 1.1.24, compare stacks by this. */
		@Override
		public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
			return ViewerItemKinds.textOf(stack);
		}
	}
}
