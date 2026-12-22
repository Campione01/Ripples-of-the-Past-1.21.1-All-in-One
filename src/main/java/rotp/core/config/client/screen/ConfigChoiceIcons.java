package rotp.core.config.client.screen;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.config.editor.ConfigChoices.IconKind;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.util.mod.LogOnce;

/**
 * What the settings' lists draw beside an offered item, by the kind of icon its source names ({@link IconKind}). The core
 * draws a Stand's head and an item; a creature's look is registered by whoever knows creatures, so the settings need not
 * know them. An item no renderer draws gets the core's question mark.
 */
public final class ConfigChoiceIcons {
	/** Draws the icon of the item with this id, {@code size} square at x, y; false when it has nothing to draw for it. */
	@FunctionalInterface
	public interface Renderer {
		boolean render(GuiGraphics graphics, String id, int x, int y, int size);
	}

	static final ResourceLocation UNKNOWN = ResourceLocation.withDefaultNamespace("textures/entity_icon/unknown.png");
	private static final Map<IconKind, Renderer> RENDERERS = new ConcurrentHashMap<>();

	// made on the first Stand drawn, so this class loads without the Stand registry and story parts
	private static final class Views {
		static final StandViews STAND_VIEWS = new StandViews();
	}

	static {
		RENDERERS.put(IconKind.STAND, ConfigChoiceIcons::stand);
		RENDERERS.put(IconKind.ITEM, ConfigChoiceIcons::item);
	}

	private ConfigChoiceIcons() {}

	/** Draws this kind's icons from now on; a second call for the same kind replaces the first. Client side, at setup. */
	public static void register(IconKind kind, Renderer renderer) {
		if (kind == IconKind.NONE) {
			throw new IllegalArgumentException("Nothing is drawn for NONE");
		}
		RENDERERS.put(kind, renderer);
	}

	/** Whether this kind has an icon to show at all; NONE has none and takes no room. */
	public static boolean shows(IconKind kind) {
		return kind != IconKind.NONE;
	}

	/** The item's icon, or the question mark when its kind's renderer has nothing for it. */
	public static void render(GuiGraphics graphics, IconKind kind, String id, int x, int y, int size) {
		if (kind == IconKind.NONE) {
			return;
		}
		if (!drawn(RENDERERS.get(kind), graphics, id, x, y, size)) {
			RenderSystem.enableBlend();
			graphics.blit(UNKNOWN, x, y, size, size, 0, 0, 16, 16, 16, 16);
		}
	}

	/** The renderer this kind has now, null when none is registered (ENTITY until a creature lane registers one). */
	@Nullable
	static Renderer renderer(IconKind kind) {
		return RENDERERS.get(kind);
	}

	/** Whether the renderer drew the item; false, and so the question mark, when there is none, it has nothing or it fails. */
	static boolean drawn(@Nullable Renderer renderer, GuiGraphics graphics, String id, int x, int y, int size) {
		if (renderer == null) {
			return false;
		}
		try {
			return renderer.render(graphics, id, x, y, size);
		}
		// an add-on's renderer that fails costs its icon, never the list
		catch (RuntimeException broken) {
			LogOnce.warn(JojoMod.getLogger(), renderer.getClass(), "The icon renderer {} failed at {}; a question mark is shown",
					renderer.getClass().getName(), id, broken);
			return false;
		}
	}

	private static boolean stand(GuiGraphics graphics, String id, int x, int y, int size) {
		ResourceLocation location = ResourceLocation.tryParse(id);
		if (location == null || !JojoRegistries.DEFAULT_STANDS_REG.containsKey(location)) {
			return false;
		}
		StandViews.View view = Views.STAND_VIEWS.view(location);
		if (view.icon() == null) {
			return false;
		}
		RenderSystem.enableBlend();
		view.icon().render(graphics.pose(), x, y, size, size, BlitFloat.NO_TINT);
		return true;
	}

	private static boolean item(GuiGraphics graphics, String id, int x, int y, int size) {
		ResourceLocation location = ResourceLocation.tryParse(id);
		Item item = location != null ? BuiltInRegistries.ITEM.get(location) : Items.AIR;
		if (item == Items.AIR) {
			return false;
		}
		graphics.pose().pushPose();
		graphics.pose().translate(x, y, 0);
		graphics.pose().scale(size / 16F, size / 16F, 1);
		graphics.renderItem(new ItemStack(item), 0, 0);
		graphics.pose().popPose();
		return true;
	}
}
