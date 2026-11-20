package rotp.core.client.standskin;

import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/** The order {@link StandSkinsLoader#getSkin(rotp.core.powersystem.standpower.entity.StandEntity)} chooses in. */
final class StandSkinChoice {

	/**
	 * @param loadedForStand the loaded skin of a Stand type by skin id (the default skin's id is the type's), or null
	 * @param override       the add-on providers' loaded skin, or null
	 */
	@Nullable
	static <S> S choose(ResourceLocation standId, Optional<ResourceLocation> selectedSkin,
			BiFunction<ResourceLocation, ResourceLocation, S> loadedForStand, Supplier<S> override) {
		if (standId == null) {
			return null;
		}
		if (selectedSkin.isPresent()) {
			S chosen = loadedForStand.apply(standId, selectedSkin.get());
			if (chosen != null) {
				return chosen;
			}
		}
		S overridden = override.get();
		if (overridden != null) {
			return overridden;
		}
		return loadedForStand.apply(standId, standId);
	}

	private StandSkinChoice() {}
}
