package rotp.core.client.ui.hamonkit;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import rotp.core.core.JojoMod;

/** The textures of the Hamon window kit, and the frame and tabs baked once for each theme that draws them. */
public final class HamonKitTextures {
	public static final ResourceLocation WINDOW = JojoMod.resLoc("textures/gui/hamon_window.png");
	public static final ResourceLocation SLOTS = JojoMod.resLoc("textures/gui/hamon_window_2.png");
	public static final ResourceLocation TABS = JojoMod.resLoc("textures/gui/vanilla/screen_tabs.png");
	public static final ResourceLocation BAR_FILL = JojoMod.resLoc("textures/gui/hamon_kit/bar_fill.png");
	public static final ResourceLocation SLOT_HOVER = JojoMod.resLoc("textures/gui/hamon_kit/slot_hover.png");
	public static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
	public static final int SIZE = 256;

	private static final Map<String, ResourceLocation> BAKED = new HashMap<>();

	private HamonKitTextures() {}

	/** hamon_window.png with its window in the theme's frame; the plain file for the 1.16 look. */
	public static ResourceLocation window(HamonTheme theme) {
		return plain(theme) ? WINDOW : baked("window", theme, WINDOW, HamonBake::window);
	}

	/** screen_tabs.png in the theme's frame. */
	public static ResourceLocation tabs(HamonTheme theme) {
		return plain(theme) ? TABS : baked("tabs", theme, TABS, HamonBake::tabs);
	}

	private static boolean plain(HamonTheme theme) {
		return theme.frame() == 0xFFFFFF && theme.spec.grain() == null && theme.spec.trim() == null;
	}

	private interface Bake {
		int[] apply(int[] source, int width, HamonTheme theme);
	}

	private static ResourceLocation baked(String kind, HamonTheme theme, ResourceLocation source, Bake bake) {
		String key = kind + "/" + theme.bakeKey();
		ResourceLocation id = BAKED.get(key);
		if (id != null) {
			return id;
		}
		try (NativeImage image = read(source)) {
			int width = image.getWidth();
			int height = image.getHeight();
			int[] pixels = argb(image);
			int[] out = bake.apply(pixels, width, theme);
			NativeImage result = new NativeImage(width, height, false);
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < width; x++) {
					result.setPixelRGBA(x, y, swapRedBlue(out[y * width + x]));
				}
			}
			id = JojoMod.resLoc("hamon_kit/" + key);
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(result));
		}
		catch (IOException | RuntimeException e) {
			JojoMod.getLogger().warn("Could not theme {} for the Hamon window", source, e);
			id = source;
		}
		BAKED.put(key, id);
		return id;
	}

	/** The image's pixels as 0xAARRGGBB rows. */
	static int[] argb(NativeImage image) {
		int width = image.getWidth();
		int height = image.getHeight();
		int[] pixels = new int[width * height];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				pixels[y * width + x] = swapRedBlue(image.getPixelRGBA(x, y));
			}
		}
		return pixels;
	}

	/** NativeImage keeps 0xAABBGGRR; this turns it into 0xAARRGGBB and back. */
	static int swapRedBlue(int color) {
		return color & 0xFF00FF00 | (color & 0xFF) << 16 | color >> 16 & 0xFF;
	}

	static NativeImage read(ResourceLocation location) throws IOException {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(location);
		if (resource.isEmpty()) {
			throw new IOException("missing " + location);
		}
		try (InputStream in = resource.get().open()) {
			// RGBA whatever the file keeps: getPixelRGBA refuses anything else
			return NativeImage.read(NativeImage.Format.RGBA, in);
		}
	}

	/** Lets go of every baked texture; the next draw bakes again from the reloaded files. */
	static void clear() {
		TextureManager textures = Minecraft.getInstance().getTextureManager();
		BAKED.values().forEach(id -> {
			if (!id.equals(WINDOW) && !id.equals(TABS)) {
				textures.release(id);
			}
		});
		BAKED.clear();
	}
}
