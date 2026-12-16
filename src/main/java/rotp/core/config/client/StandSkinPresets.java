package rotp.core.config.client;

import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.TreeMap;

import org.slf4j.Logger;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;

/**
 * The skin a player picked ahead for each Stand (client_settings.json, {@code standSkinPresets}): the skin a Stand puts on
 * when the player gains it with none of its own chosen. It stays on this computer for every world and server. Stands of
 * mods not loaded now keep their entries for when the mod comes back; a newer version's file is kept as it is.
 */
public class StandSkinPresets {
	public static final int VERSION = 1;
	static final String KEY = "standSkinPresets";
	private static final Logger LOGGER = LogUtils.getLogger();
	private static boolean newerVersionLogged;

	public int version = VERSION;
	/** Stand id to skin id, both {@code namespace:path}; a Stand with no entry wears the mod's default. */
	public Map<String, String> skins = new TreeMap<>();

	void sanitize() {
		if (version > VERSION && !newerVersionLogged) {
			newerVersionLogged = true;
			LOGGER.warn("The Stand skin presets were saved by a newer version ({}); their entries are kept as they are", version);
		}
		if (version < 1) {
			version = VERSION;
		}
		Map<String, String> kept = new TreeMap<>();
		if (skins != null) {
			for (Entry<String, String> entry : skins.entrySet()) {
				if (isKept(entry.getKey(), entry.getValue())) {
					kept.put(entry.getKey(), entry.getValue());
				}
			}
		}
		skins = kept;
	}

	// the default skin's id is the Stand's own, and choosing it is choosing none
	private static boolean isKept(String standId, String skinId) {
		return ClientModSettings.HudLayoutSettings.isValidKey(standId) && ClientModSettings.HudLayoutSettings.isValidKey(skinId)
				&& !standId.equals(skinId);
	}

	/** The skin picked for this Stand, or empty for none. */
	public Optional<ResourceLocation> get(ResourceLocation standId) {
		String skin = skins != null ? skins.get(standId.toString()) : null;
		return skin != null ? Optional.ofNullable(ResourceLocation.tryParse(skin)) : Optional.empty();
	}

	/** Picks this skin for the Stand; empty, or the Stand's default skin, takes the pick back. */
	public void set(ResourceLocation standId, Optional<ResourceLocation> skinId) {
		if (skins == null) {
			skins = new TreeMap<>();
		}
		String stand = standId.toString();
		String skin = skinId.map(ResourceLocation::toString).orElse(null);
		if (skin != null && isKept(stand, skin)) {
			skins.put(stand, skin);
		}
		else {
			skins.remove(stand);
		}
	}

	/** The pick of the game's settings for this Stand; empty before they are read. */
	public static Optional<ResourceLocation> of(ResourceLocation standId) {
		return ClientModSettings.getInstance() != null ? ClientModSettings.getSettingsReadOnly().standSkinPresets.get(standId)
				: Optional.empty();
	}

	/** Saves a pick in the game's settings (empty: none); a pick equal to the saved one writes nothing. */
	public static void choose(ResourceLocation standId, Optional<ResourceLocation> skinId) {
		if (ClientModSettings.getInstance() != null && !of(standId).equals(skinId.filter(skin -> !skin.equals(standId)))) {
			ClientModSettings.edit(settings -> settings.standSkinPresets.set(standId, skinId), false);
		}
	}

	/** Before the file is read: an entry of the wrong kind is dropped alone, as Gson would refuse the whole file over it. */
	static void normalize(JsonObject settings) {
		JsonElement presets = settings.get(KEY);
		if (presets == null) {
			return;
		}
		if (!presets.isJsonObject()) {
			settings.remove(KEY);
			return;
		}
		JsonObject presetsObject = presets.getAsJsonObject();
		JsonElement version = presetsObject.get("version");
		if (version != null && !(version.isJsonPrimitive() && version.getAsJsonPrimitive().isNumber()
				&& version.getAsDouble() == Math.rint(version.getAsDouble()) && Math.abs(version.getAsDouble()) <= Integer.MAX_VALUE)) {
			presetsObject.remove("version");
		}
		JsonElement skins = presetsObject.get("skins");
		if (skins == null) {
			return;
		}
		if (!skins.isJsonObject()) {
			presetsObject.remove("skins");
			return;
		}
		JsonObject kept = new JsonObject();
		for (Entry<String, JsonElement> entry : skins.getAsJsonObject().entrySet()) {
			JsonElement skin = entry.getValue();
			if (skin != null && skin.isJsonPrimitive() && skin.getAsJsonPrimitive().isString()) {
				kept.add(entry.getKey(), skin);
			}
		}
		presetsObject.add("skins", kept);
	}
}
