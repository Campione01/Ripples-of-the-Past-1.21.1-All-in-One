package rotp.core.client.standskin;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.api.client.render.StandSkinOverrides;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.resources.ResourceLocation;

/**
 * The loaded skins of one resource reload, as {@link StandSkinsLoader} looks them up: by Stand type and selected id, by
 * a Stand entity (with the add-on providers of {@link StandSkinOverrides}) and by skin id. Each reload replaces the
 * whole index with new {@link StandSkin} objects. Client thread only.
 */
final class StandSkinIndex {
	private final Map<ResourceLocation, Map<ResourceLocation, StandSkin>> skins = new HashMap<>();
	private final Map<ResourceLocation, List<StandSkin>> skinsByStand = new HashMap<>();
	private final Map<ResourceLocation, StandSkin> defaultSkins = new HashMap<>();
	private final Map<ResourceLocation, StandSkin> skinsById = new HashMap<>();
	private final Function<ResourceLocation, StandSkin> byId = skinsById::get;

	/** Replaces every skin with {@code loaded} (one skin per id, as the reload prepares them). */
	void rebuild(Collection<StandSkin> loaded) {
		skins.clear();
		skinsByStand.clear();
		defaultSkins.clear();
		skinsById.clear();
		for (StandSkin skin : loaded) {
			skinsById.put(skin.skinId, skin);
			skins.computeIfAbsent(skin.standTypeId, __ -> new HashMap<>()).put(skin.skinId, skin);
			if (skin.isDefault) {
				defaultSkins.put(skin.standTypeId, skin);
			}
		}
		for (var standSkinsEntry : skins.entrySet()) {
			ResourceLocation standId = standSkinsEntry.getKey();
			List<StandSkin> standSkins = standSkinsEntry.getValue().values().stream()
					.sorted(Comparator.<StandSkin>comparingInt(skin -> skinPriority(skin, standId))
							.thenComparing(skin -> skin.skinId))
					.toList();
			StandSkin defaultStandSkin = defaultSkins.get(standId);
			for (StandSkin skin : standSkins) {
				skin.defaultSkin = defaultStandSkin;
			}
			skinsByStand.put(standId, Collections.unmodifiableList(standSkins));
		}
	}

	/** How many Stand types have skins. */
	int standCount() {
		return skins.size();
	}

	@Nullable
	StandSkin defaultSkin(ResourceLocation standId) {
		return defaultSkins.get(standId);
	}

	@Nullable
	StandSkin byId(ResourceLocation skinId) {
		return skinId != null ? skinsById.get(skinId) : null;
	}

	List<StandSkin> skinsOf(ResourceLocation standId) {
		List<StandSkin> standSkins = skinsByStand.get(standId);
		return standSkins != null ? standSkins : Collections.emptyList();
	}

	/** The selected skin when it is loaded for {@code standId}, otherwise the type's default skin. */
	@Nullable
	StandSkin fromId(ResourceLocation standId, Optional<ResourceLocation> selectedSkin) {
		if (standId == null) {
			return null;
		}
		if (selectedSkin.isPresent()) {
			StandSkin selected = loaded(standId, selectedSkin.get());
			if (selected != null) {
				return selected;
			}
		}
		return defaultSkins.get(standId);
	}

	/**
	 * A Stand entity's skin: the selected skin when it is loaded for {@code standId}, otherwise the first provider's
	 * loaded skin, otherwise the type's default skin. With no provider registered this is {@link #fromId}.
	 */
	@Nullable
	StandSkin forEntity(@Nullable StandEntity entity, ResourceLocation standId,
			Optional<ResourceLocation> selectedSkin) {
		if (standId == null) {
			return null;
		}
		if (selectedSkin.isPresent()) {
			StandSkin selected = loaded(standId, selectedSkin.get());
			if (selected != null) {
				return selected;
			}
		}
		if (StandSkinOverrides.hasProviders()) {
			StandSkin overridden = StandSkinOverrides.resolve(entity, byId);
			if (overridden != null) {
				return overridden;
			}
		}
		return defaultSkins.get(standId);
	}

	@Nullable
	private StandSkin loaded(ResourceLocation standId, ResourceLocation skinId) {
		Map<ResourceLocation, StandSkin> standSkins = skins.get(standId);
		return standSkins != null ? standSkins.get(skinId) : null;
	}

	private static int skinPriority(StandSkin skin, ResourceLocation standId) {
		if (standId.equals(skin.skinId)) return 1;
		if (standId.getNamespace().equals(skin.skinId.getNamespace())) return 2;
		return 3;
	}
}
