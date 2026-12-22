package rotp.core.api.client;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsScreen;
import rotp.core.client.standskin.StandSkinsScreen.SkinView;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;

/**
 * A Stand's own card on the skins page, which is also its model on the Stand's page: an add-on whose Stand is not drawn as the
 * core draws one registers a {@link SkinView} of its own in its client setup.
 */
public final class StandSkinViews {
	private static final Map<ResourceLocation, Factory> FACTORIES = new ConcurrentHashMap<>();

	private StandSkinViews() {}

	@FunctionalInterface
	public interface Factory {
		/** @param screen the skins page, null for the Stand's page */
		SkinView create(StandType stand, StandSkin skin, @Nullable StandSkinsScreen screen, int x, int y, int standY,
				int row, int column, boolean isBottomRow);
	}

	public static void register(ResourceLocation standId, Factory factory) {
		if (FACTORIES.putIfAbsent(Objects.requireNonNull(standId), Objects.requireNonNull(factory)) != null) {
			throw new IllegalStateException("Duplicate skin view for Stand " + standId);
		}
	}

	@SuppressWarnings("deprecation")
	public static SkinView create(StandType stand, StandSkin skin, @Nullable StandSkinsScreen screen, int x, int y, int standY,
			int row, int column, boolean isBottomRow) {
		Factory factory = FACTORIES.get(stand.getId());
		// an add-on built before this registry overrides the Stand type's method
		return factory != null ? factory.create(stand, skin, screen, x, y, standY, row, column, isBottomRow)
				: stand.makeSkinUIElement(skin, screen, x, y, standY, row, column, isBottomRow);
	}
}
