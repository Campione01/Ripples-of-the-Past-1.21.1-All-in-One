package rotp.core.modcompat.jei;

import org.jetbrains.annotations.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.StandDiscItem;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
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
		registration.registerSubtypeInterpreter(ModItems.STAND_DISC.get(), new StandOnDisc());
	}

	@Override
	public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
		registration.getCraftingCategory().addExtension(StandUserShapedRecipe.class, new JeiStandUserRecipeExtension());
	}

	private static final class StandOnDisc implements ISubtypeInterpreter<ItemStack> {
		@Override
		@Nullable
		public Object getSubtypeData(ItemStack disc, UidContext context) {
			return StandDiscItem.getStandId(disc);
		}

		/** Old JEI bookmarks and EMI's bridge, 1.1.24, compare discs by this; an empty text is a disc of no Stand. */
		@Override
		public String getLegacyStringSubtypeInfo(ItemStack disc, UidContext context) {
			ResourceLocation stand = StandDiscItem.getStandId(disc);
			return stand != null ? stand.toString() : "";
		}
	}
}
