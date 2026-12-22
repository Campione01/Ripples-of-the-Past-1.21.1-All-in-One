package rotp.core.client.ui.hamonkit;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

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
 * classic look reads none: its windows keep the quilt and the grain that the skin's colour alone makes.
 */
public final class HamonThemes {
	public static final ResourceManagerReloadListener RELOAD = manager -> clear();
	private static final Map<Key, HamonTheme> BY_SKIN = new HashMap<>();
	@Nullable
	private static HamonTheme neutral;

	/** A skin's window in one look: both are kept, so the player's switch shows on the next window opened or gone back to. */
	private record Key(ResourceLocation skinId, UiLook look) {}

	private HamonThemes() {}

	/** The theme of the player's Stand, or the 1.16 look without one. */
	public static HamonTheme current() {
		StandSkinsLoader loader = StandSkinsLoader.getInstance();
		return of(loader != null ? StandSkinsLoader.getCurSkin() : null);
	}

	public static HamonTheme of(@Nullable StandSkin skin) {
		return skin != null ? of(skin.skinId, UiLook.current(), look -> build(skin, look)) : neutral();
	}

	static HamonTheme of(ResourceLocation skinId, UiLook look, Function<UiLook, HamonTheme> maker) {
		return BY_SKIN.computeIfAbsent(new Key(skinId, look), key -> maker.apply(look));
	}

	/** What a skin's window is made of in a look; {@code file} reads its override file. */
	static HamonTheme.Spec spec(int skinColor, UiLook look, Supplier<JsonObject> file) {
		return HamonTheme.spec(skinColor, look == UiLook.CLASSIC ? null : file.get());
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

	private static HamonTheme build(StandSkin skin, UiLook look) {
		int color = skin.getColor() & 0xFFFFFF;
		ResourceLocation path = skin.getTexture(overridePath(skin.standTypeId));
		HamonTheme.Spec spec;
		try {
			spec = spec(color, look, () -> override(path));
		}
		catch (RuntimeException e) {
			JojoMod.getLogger().warn("Bad window theme {}; the skin colour alone makes it", path, e);
			spec = HamonTheme.spec(color, null);
		}
		return theme(spec);
	}

	@Nullable
	private static JsonObject override(ResourceLocation path) {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(path);
		if (resource.isPresent()) {
			try (Reader reader = resource.get().openAsReader()) {
				return JsonParser.parseReader(reader).getAsJsonObject();
			}
			catch (IOException | RuntimeException e) {
				JojoMod.getLogger().warn("Could not read the window theme {}", path, e);
			}
		}
		return null;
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
