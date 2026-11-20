package rotp.core.client.standskin;

import java.util.function.BiFunction;

import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;

/** Where a skin keeps an asset; apart from StandSkinsLoader so that a StandSkin needs none of the loader's statics. */
final class StandSkinPaths {
	static final BiFunction<ResourceLocation, ResourceLocation, ResourceLocation> REMAP = Util.memoize(
			(ResourceLocation assetPath, ResourceLocation skinId) -> ResourceLocation.fromNamespaceAndPath(
					skinId.getNamespace(),
					"stand_skins/" +
					skinId.getPath() + "/" +
					"assets/" +
					assetPath.getNamespace() + "/" + assetPath.getPath()));

	private StandSkinPaths() {}
}
