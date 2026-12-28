package rotp.core.client.ui.hamonkit;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.UiLook;
import rotp.core.core.JojoMod;

/**
 * The Hamon window's theme for each Stand skin, made when first drawn and kept until the resources reload. A skin's
 * override file is {@code ui_themes/<stand>.json} in the Stand's namespace, which a skin can replace with its own. The
 * classic look has the 1.16 window for every Stand: the official port has none of the windows drawn with this kit.
 */
public final class HamonThemes {
	public static final ResourceManagerReloadListener RELOAD = manager -> clear();
	private static final Map<ResourceLocation, HamonTheme> BY_SKIN = new HashMap<>();
	@Nullable
	private static HamonTheme neutral;

	private HamonThemes() {}

	/** The theme of the player's Stand, or the 1.16 look without one and in the classic look. */
	public static HamonTheme current() {
		StandSkinsLoader loader = StandSkinsLoader.getInstance();
		return of(loader != null ? StandSkinsLoader.getCurSkin() : null);
	}

	public static HamonTheme of(@Nullable StandSkin skin) {
		if (skin == null || UiLook.classic()) {
			return neutral();
		}
		return BY_SKIN.computeIfAbsent(skin.skinId, id -> build(skin));
	}

	/** The 1.16 Hamon window. */
	public static HamonTheme neutral() {
		if (neutral == null) {
			neutral = theme(HamonTheme.NEUTRAL);
		}
		return neutral;
	}

	public static ResourceLocation overridePath(ResourceLocation standId) {
		return ResourceLocation.fromNamespaceAndPath(standId.getNamespace(), "ui_themes/" + standId.getPath() + ".json");
	}

	private static HamonTheme build(StandSkin skin) {
		int color = skin.getColor() & 0xFFFFFF;
		ResourceLocation path = skin.getTexture(overridePath(skin.standTypeId));
		JsonObject override = null;
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(path);
		if (resource.isPresent()) {
			try (Reader reader = resource.get().openAsReader()) {
				override = JsonParser.parseReader(reader).getAsJsonObject();
			}
			catch (IOException | RuntimeException e) {
				JojoMod.getLogger().warn("Could not read the window theme {}", path, e);
			}
		}
		HamonTheme.Spec spec;
		try {
			spec = HamonTheme.spec(color, override);
		}
		catch (RuntimeException e) {
			JojoMod.getLogger().warn("Bad window theme {}; the skin colour alone makes it", path, e);
			spec = HamonTheme.spec(color, null);
		}
		return theme(spec);
	}

	private static HamonTheme theme(HamonTheme.Spec spec) {
		try (NativeImage tile = HamonKitTextures.read(spec.tile())) {
			return new HamonTheme(spec, HamonKitTextures.argb(tile), tile.getWidth());
		}
		catch (IOException | RuntimeException e) {
			JojoMod.getLogger().warn("Could not read the window tile {}", spec.tile(), e);
			if (spec == HamonTheme.NEUTRAL) {
				return new HamonTheme(spec, new int[] {0xFF000000 | HamonTheme.NEUTRAL_INSIDE}, 1);
			}
			return theme(HamonTheme.NEUTRAL);
		}
	}

	/** Drops every theme and baked texture; the next draw makes them again from the reloaded files. */
	static void clear() {
		BY_SKIN.clear();
		neutral = null;
		HamonKitTextures.clear();
	}
}
