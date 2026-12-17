package rotp.core.config.client.screen;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import rotp.core.api.client.SettingEditors;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ConfigStore;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;

/** An add-on's own editor ({@link SettingEditors}) open over the settings screen, in either look: what it reads and sends. */
final class SettingEditorHost implements SettingEditors.Setting, SettingEditors.Host {
	private final ConfigDialogParent parent;
	private final ConfigStore store;
	private final String key;
	private final String modId;
	private ConfigEntry last;

	SettingEditorHost(ConfigDialogParent parent, ConfigStore store, ConfigEntry entry) {
		this.parent = parent;
		this.store = store;
		this.key = entry.key();
		this.modId = AddonConfigKeys.modId(key);
		this.last = entry;
	}

	/** The setting's editor: the add-on's own where it registered one, else the screen's. */
	static Screen editor(ConfigDialogParent parent, ConfigStore store, ConfigEntry entry) {
		Screen addons = open(parent, store, entry);
		return addons != null ? addons : ownEditor(parent, store, entry);
	}

	/** The screen's own editor: a colour's palette, a list's tick boxes, or the plain list editor. */
	static Screen ownEditor(ConfigDialogParent parent, ConfigStore store, ConfigEntry entry) {
		return ConfigWidgetRules.isColor(entry) ? new ConfigColorScreen(parent, store, entry)
				: ConfigWidgetRules.isChecklist(entry) ? new ConfigChecklistScreen(parent, store, entry)
				: new ConfigListEditScreen(parent, store, entry);
	}

	/** The add-on's editor of that setting, or null for the screen's own: none registered, not an add-on's, or it threw. */
	static @Nullable Screen open(ConfigDialogParent parent, ConfigStore store, ConfigEntry entry) {
		if (!ConfigWidgetRules.isAddon(entry)) {
			return null;
		}
		String modId = AddonConfigKeys.modId(entry.key());
		SettingEditors.Factory factory = SettingEditors.factory(modId, entry.key().substring(modId.length() + 1));
		if (factory == null) {
			return null;
		}
		try {
			return factory.create(new SettingEditorHost(parent, store, entry));
		}
		catch (RuntimeException failure) {
			JojoMod.LOGGER.warn("The editor {} registered for {} failed; the screen's own opens", factory, entry.key(), failure);
			return null;
		}
	}

	@Override
	public ConfigEntry entry() {
		ConfigEntry fresh = store.entry(key);
		if (fresh != null) {
			last = fresh;
		}
		return last;
	}

	@Override
	public JsonElement shown() {
		return shownOf(entry());
	}

	@Override
	public @Nullable JsonElement shown(String path) {
		ConfigEntry other = store.entry(modId + '/' + path);
		return other != null ? shownOf(other) : null;
	}

	private JsonElement shownOf(ConfigEntry entry) {
		// the classic look keeps a change for Apply
		if (parent instanceof ClassicConfigScreen classic) {
			return classic.shown(entry);
		}
		JsonElement pending = store.pending(entry.key());
		return pending != null ? pending : entry.value();
	}

	@Override
	public boolean editable() {
		return store.access() == ConfigStore.Access.EDITABLE;
	}

	@Override
	public boolean classicLook() {
		return parent instanceof ClassicConfigScreen;
	}

	@Override
	public boolean set(JsonElement value) {
		return editable() && store.set(key, value);
	}

	@Override
	public boolean waiting() {
		return store.pending(key) != null || store.busy();
	}

	@Override
	public @Nullable String refusal() {
		return store.refusal(key);
	}

	@Override
	public void close() {
		Minecraft.getInstance().setScreen(parent.screen());
	}

	@Override
	public void openOwnEditor() {
		Minecraft.getInstance().setScreen(ownEditor(parent, store, entry()));
	}

	@Override
	public void resizeBehind(Minecraft minecraft, int width, int height) {
		parent.resize(minecraft, width, height);
	}

	@Override
	public void tickBehind() {
		parent.stepStores(net.minecraft.Util.getMillis());
	}

	@Override
	public void renderBehind(GuiGraphics graphics, float partialTick) {
		parent.renderBehindDialog(graphics, partialTick);
	}

	@Override
	public boolean pausesBehind() {
		return parent.isPauseScreen();
	}
}
