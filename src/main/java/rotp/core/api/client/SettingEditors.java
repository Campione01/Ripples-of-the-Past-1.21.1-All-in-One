package rotp.core.api.client;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import com.google.gson.JsonElement;

import rotp.core.config.editor.ConfigEntry;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * An add-on's own editor for one of its settings on the JoJo menu's settings screen, in both looks: the setting's button
 * opens it in place of the screen's list or colour editor. A setting edited in place on its row (a switch, a number, a
 * choice) has no button and so never opens one. Register on the client, for instance in FMLClientSetupEvent; a factory
 * that throws leaves the screen's own editor. Client side, on the client thread.
 * <p>
 * {@code path} is the setting's place in its mod's file as the screen names it after the mod id: the TOML groups and the
 * key joined by dots, as {@code "Settings.standTierOverrides"} for {@code [Settings] standTierOverrides}.
 */
public final class SettingEditors {
	private static final Map<String, Factory> FACTORIES = new ConcurrentHashMap<>();

	private SettingEditors() {}

	/** One setting as the settings screen holds it while its editor is open. */
	public interface Setting {
		/** The setting as the server last answered: its key, kind, default, bounds, name's text key and value. */
		ConfigEntry entry();

		/**
		 * The value the settings screen shows for it now: a change still waiting for the server's answer, or in the classic
		 * look for Apply, included.
		 */
		JsonElement shown();

		/** The same for another setting of the same mod and file, by its path; null when the server lists no such setting. */
		@Nullable
		JsonElement shown(String path);

		/** Whether the player may change it; a server setting he may only read is shown, not changed. */
		boolean editable();

		/** Whether the settings screen it came from is the classic look's. */
		boolean classicLook();

		/** Sends a new value as the screen's own editors do: false when it cannot be sent at all. */
		boolean set(JsonElement value);

		/** Whether a value sent is still waiting for the server's answer; then {@link #entry()} holds what it kept. */
		boolean waiting();

		/** The text key of the server's reason for refusing the last value sent, null when it gave none. */
		@Nullable
		String refusal();

		/** Back to the settings screen. */
		void close();

		/** The settings screen's own editor of the setting (its list or colour editor) in place of this one. */
		void openOwnEditor();
	}

	@FunctionalInterface
	public interface Factory {
		Screen create(Setting setting);
	}

	/**
	 * A screen for such an editor: the settings screen goes on running (answers from the server arrive) and is drawn dimmed
	 * behind it, and Escape goes back to it. Draw the editor's own window and widgets in {@link #renderEditor}, which is
	 * drawn over that screen; a vanilla tooltip would be drawn under the dimming, so draw hover text there too.
	 */
	public abstract static class EditorScreen extends Screen {
		protected final Setting setting;

		protected EditorScreen(Setting setting, Component title) {
			super(title);
			this.setting = Objects.requireNonNull(setting, "setting");
		}

		@Override
		protected void init() {
			if (setting instanceof Host host) {
				host.resizeBehind(minecraft, width, height);
			}
		}

		@Override
		public void tick() {
			if (setting instanceof Host host) {
				host.tickBehind();
			}
		}

		@Override
		public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			if (setting instanceof Host host) {
				host.renderBehind(graphics, partialTick);
				graphics.pose().pushPose();
				graphics.pose().translate(0, 0, 500);
				graphics.fill(0, 0, width, height, 0x66101018);
				graphics.pose().popPose();
			}
			else {
				super.renderBackground(graphics, mouseX, mouseY, partialTick);
			}
		}

		@Override
		public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			renderBackground(graphics, mouseX, mouseY, partialTick);
			graphics.pose().pushPose();
			// over the settings screen behind, its items and the dimming included
			graphics.pose().translate(0, 0, 500);
			renderEditor(graphics, mouseX, mouseY, partialTick);
			graphics.pose().popPose();
		}

		/** The editor's window and widgets; by default only its widgets. */
		protected void renderEditor(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			for (Renderable renderable : renderables) {
				renderable.render(graphics, mouseX, mouseY, partialTick);
			}
		}

		@Override
		public void onClose() {
			setting.close();
		}

		@Override
		public boolean isPauseScreen() {
			return !(setting instanceof Host host) || host.pausesBehind();
		}
	}

	/** What the settings screen does for an editor open over it. */
	@ApiStatus.Internal
	public interface Host {
		void resizeBehind(net.minecraft.client.Minecraft minecraft, int width, int height);

		void tickBehind();

		void renderBehind(GuiGraphics graphics, float partialTick);

		boolean pausesBehind();
	}

	/** The editor of that setting of that mod; a later registration for the same setting replaces an earlier one. */
	public static void register(String modId, String path, Factory factory) {
		if (modId == null || modId.isBlank() || path == null || path.isBlank()) {
			throw new IllegalArgumentException("A setting editor needs its mod id and the setting's path");
		}
		FACTORIES.put(modId + '/' + path, Objects.requireNonNull(factory, "factory"));
	}

	@ApiStatus.Internal
	@Nullable
	public static Factory factory(String modId, String path) {
		return FACTORIES.get(modId + '/' + path);
	}
}
