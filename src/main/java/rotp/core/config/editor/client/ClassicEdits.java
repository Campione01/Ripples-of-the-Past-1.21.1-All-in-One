package rotp.core.config.editor.client;

import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonElement;

import rotp.core.config.editor.ConfigEntry;

/**
 * The classic look's edits in hand, as the official screen keeps them: a value waits here until Apply, or until the player
 * leaves the tab, the mod, the Stand or the screen; Cancel drops them. A value set back to what the store holds is no edit.
 */
public final class ClassicEdits {
	private final Map<String, JsonElement> edits = new LinkedHashMap<>();

	/** What the row shows: the edit in hand, else the value on its way to the server, else the stored one. */
	public JsonElement shown(ConfigStore store, ConfigEntry entry) {
		JsonElement edit = edits.get(entry.key());
		return edit != null ? edit : held(store, entry);
	}

	private static JsonElement held(ConfigStore store, ConfigEntry entry) {
		JsonElement pending = store.pending(entry.key());
		return pending != null ? pending : entry.value();
	}

	public void edit(ConfigStore store, ConfigEntry entry, JsonElement value) {
		if (value.equals(held(store, entry))) {
			edits.remove(entry.key());
		}
		else {
			edits.put(entry.key(), value);
		}
	}

	public boolean hasChanges(ConfigStore store) {
		return edits.entrySet().stream().anyMatch(edit -> {
			ConfigEntry entry = store.entry(edit.getKey());
			return entry != null && !edit.getValue().equals(held(store, entry));
		});
	}

	/** Sends every edit that still differs, in the order made; the number sent. */
	public int apply(ConfigStore store) {
		int sent = 0;
		for (Map.Entry<String, JsonElement> edit : edits.entrySet()) {
			ConfigEntry entry = store.entry(edit.getKey());
			if (entry != null && !edit.getValue().equals(held(store, entry)) && store.set(edit.getKey(), edit.getValue())) {
				sent++;
			}
		}
		edits.clear();
		return sent;
	}

	public void cancel() {
		edits.clear();
	}
}
