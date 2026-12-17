package rotp.core.config.client.screen;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rotp.core.api.client.SettingEditors;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Restart;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.client.ConfigStore;

/**
 * An add-on's own editor for one of its settings (SettingEditors): found by its mod and path only, given what the settings
 * screen shows and sending as the screen's own editors do, falling back to the screen's own when it throws, and opened
 * first by both looks.
 */
public final class SettingEditorsSmokeTest {
	private static final String LIST = "rotp_test/Settings.tiers";
	private static final String WEIGHT = "rotp_test/Settings.commonWeight";	private static int checks;

	private SettingEditorsSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Setting editors smoke test passed (" + checks + " checks)");
	}

	static void run() {
		SettingEditors.Factory own = setting -> null;
		SettingEditors.register("rotp_test", "Settings.tiers", own);
		check(SettingEditors.factory("rotp_test", "Settings.tiers") == own, "a registered editor is not found by its mod and path");
		check(SettingEditors.factory("rotp_test", "Settings.other") == null && SettingEditors.factory("rotp_other", "Settings.tiers") == null,
				"an editor is found for another setting or another mod");
		boolean refused = false;
		try {
			SettingEditors.register(" ", "Settings.tiers", own);
		}
		catch (IllegalArgumentException expected) {
			refused = true;
		}
		check(refused, "an editor without its mod id was taken");

		FakeStore store = new FakeStore();
		store.put(entry(LIST, Kind.LIST, list("a:x=rare")));
		store.put(entry(WEIGHT, Kind.DECIMAL, new JsonPrimitive(10.0D)));
		FakeParent parent = new FakeParent(store);
		List<SettingEditors.Setting> given = new ArrayList<>();
		SettingEditors.register("rotp_test", "Settings.tiers", setting -> {
			given.add(setting);
			return null;
		});
		SettingEditorHost.open(parent, store, store.entry(LIST));
		check(given.size() == 1, "the screen did not ask the add-on's editor");
		SettingEditors.Setting setting = given.get(0);
		check(setting.entry().key().equals(LIST) && setting.shown().equals(list("a:x=rare")) && !setting.classicLook(),
				"the editor is not given its setting as the paper screen shows it");
		store.pending.put(WEIGHT, new JsonPrimitive(4.0D));
		check(new JsonPrimitive(4.0D).equals(setting.shown("Settings.commonWeight")) && setting.shown("Settings.missing") == null,
				"another setting of the mod is not read as the screen shows it, a change on its way included");
		check(setting.editable() && setting.set(list("a:x=7.5")) && store.sent.equals(Map.of(LIST, list("a:x=7.5"))) && setting.waiting()
						&& new JsonPrimitive(4.0D).equals(setting.shown("Settings.commonWeight")),
				"a value is not sent as the screen's own editors send it, or not waited for");
		store.pending.clear();
		store.refusals.put(LIST, "rotp_test.refused");
		store.refusals.put(WEIGHT, "rotp_test.other");
		check("rotp_test.refused".equals(setting.refusal()), "the server's reason for refusing the value is not the editor's");
		store.access = ConfigStore.Access.READ_ONLY;
		store.sent.clear();
		check(!setting.editable() && !setting.set(list("a:x=1")) && store.sent.isEmpty(),
				"a player who may only read the setting sent a value");

		SettingEditors.register("rotp_test", "Settings.tiers", setting2 -> {
			throw new IllegalStateException("broken editor");
		});
		check(SettingEditorHost.open(parent, store, store.entry(LIST)) == null, "an editor that throws is not left for the screen's own");
		ConfigEntry core = entry("Stand settings.dropStandDisc", Kind.BOOLEAN, new JsonPrimitive(false));
		SettingEditors.register("Stand settings", "dropStandDisc", setting2 -> {
			throw new AssertionError("a core setting opened an add-on's editor");
		});
		check(SettingEditorHost.open(parent, store, core) == null, "a core setting is offered to an add-on's editor");

		SettingEditors.Setting[] opened = new SettingEditors.Setting[1];
		Screen table = new SettingEditors.EditorScreen(setting, Component.literal("table")) {};
		SettingEditors.register("rotp_test", "Settings.tiers", setting2 -> {
			opened[0] = setting2;
			return table;
		});
		Screen shown;
		try {
			shown = SettingEditorHost.editor(parent, store, store.entry(LIST));
		}
		catch (LinkageError screensOwn) {
			// the screen's own editors need the game's language, which this test does not load
			shown = null;
		}
		check(shown == table && opened[0] != null, "the add-on's editor is not the one that opens");

		String classic = compact(read("src/main/java/rotp/core/config/client/screen/ClassicConfigScreen.java"));
		String paper = compact(read("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java"));
		check(classic.contains("privatevoidopenEditor(ConfigEntryentry){minecraft.setScreen(SettingEditorHost.editor(this,tabStore(),entry));}"),
				"the classic look does not open an add-on's editor first");
		check(paper.contains("minecraft.setScreen(SettingEditorHost.editor(this,storeOf(entry.key()),entry));"),
				"the paper look does not open an add-on's editor first");
		String host = compact(read("src/main/java/rotp/core/config/client/screen/SettingEditorHost.java"));
		check(host.contains("if(parentinstanceofClassicConfigScreenclassic){returnclassic.shown(entry);}"),
				"the classic look's changes waiting for Apply are not what the editor reads");
		check(host.contains("publicvoidopenOwnEditor(){Minecraft.getInstance().setScreen(ownEditor(parent,store,entry()));}"),
				"the editor's way back to the screen's own editor opens something else");
		// the screens themselves need the game's language loaded: their choice is read from the source
		check(host.contains("returnaddons!=null?addons:ownEditor(parent,store,entry);")
						&& host.contains("returnConfigWidgetRules.isColor(entry)?newConfigColorScreen(parent,store,entry)"
								+ ":ConfigWidgetRules.isChecklist(entry)?newConfigChecklistScreen(parent,store,entry)"
								+ ":newConfigListEditScreen(parent,store,entry);"),
				"a setting with no editor of its add-on's does not open the screen's own colour, checklist or list editor");
	}

	private static ConfigEntry entry(String key, Kind kind, JsonElement value) {
		int dot = key.lastIndexOf('.');
		return new ConfigEntry(key, key.substring(0, Math.max(dot, 0)), Side.SERVER, kind, kind == Kind.LIST ? Kind.STRING : null,
				value, value, null, null, List.of(), Restart.NONE, false, null);
	}

	private static JsonArray list(String... items) {
		JsonArray array = new JsonArray();
		for (String item : items) {
			array.add(item);
		}
		return array;
	}

	private static String read(String path) {
		try {
			return Files.readString(Path.of(path));
		}
		catch (IOException failure) {
			throw new UncheckedIOException(failure);
		}
	}

	private static String compact(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static final class FakeStore implements ConfigStore {
		final Map<String, ConfigEntry> entries = new LinkedHashMap<>();
		final Map<String, JsonElement> pending = new LinkedHashMap<>();
		final Map<String, JsonElement> sent = new LinkedHashMap<>();
		final Map<String, String> refusals = new LinkedHashMap<>();
		Access access = Access.EDITABLE;

		void put(ConfigEntry entry) {
			entries.put(entry.key(), entry);
		}

		@Override
		public Access access() {
			return access;
		}

		@Override
		public List<ConfigEntry> entries() {
			return List.copyOf(entries.values());
		}

		@Override
		public @Nullable ConfigEntry entry(String key) {
			return entries.get(key);
		}

		@Override
		public @Nullable JsonElement pending(String key) {
			return pending.get(key);
		}

		@Override
		public boolean busy() {
			return !pending.isEmpty();
		}

		@Override
		public @Nullable String refusal(String key) {
			return refusals.get(key);
		}

		@Override
		public boolean set(String key, JsonElement value) {
			if (access != Access.EDITABLE) {
				return false;
			}
			sent.put(key, value);
			pending.put(key, value);
			return true;
		}

		@Override
		public boolean reset(String key) {
			return false;
		}

		@Override
		public boolean resetKeys(List<String> keys, @Nullable Consumer<ConfigEditResult> done) {
			return false;
		}

		@Override
		public boolean resetAll(Predicate<ConfigEntry> onPage, @Nullable Consumer<ConfigEditResult> done) {
			return false;
		}

		@Override
		public void tick(long nowMillis) {}

		@Override
		public @Nullable Notice takeNotice() {
			return null;
		}
	}

	private record FakeParent(ConfigStore store) implements ConfigDialogParent {
		@Override
		public Screen screen() {
			return null;
		}

		@Override
		public void resize(Minecraft minecraft, int width, int height) {}

		@Override
		public boolean isPauseScreen() {
			return true;
		}

		@Override
		public void stepStores(long now) {}

		@Override
		public void renderBehindDialog(GuiGraphics graphics, float partialTick) {}

		@Override
		public void setStatus(Component text, boolean error) {}
	}
}
