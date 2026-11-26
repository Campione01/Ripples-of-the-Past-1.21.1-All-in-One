package rotp.core.config.editor;

import java.util.List;
import javax.annotation.Nullable;

import com.google.gson.JsonElement;

/**
 * What an edit did. A refusal may name why in {@code reasonKey}, a translation key: the source's reason a marked list's
 * prefix cannot be set on an item ({@link ConfigChoices.MarkUse}); null for every other result.
 */
public record ConfigEditResult(Status status, @Nullable String key, List<Change> changes, @Nullable String reasonKey) {
	public ConfigEditResult {
		changes = List.copyOf(changes);
	}

	public ConfigEditResult(Status status, @Nullable String key, List<Change> changes) {
		this(status, key, changes, null);
	}

	public static ConfigEditResult ok(List<Change> changes) {
		return new ConfigEditResult(Status.OK, null, changes);
	}

	public static ConfigEditResult error(Status status, @Nullable String key) {
		return new ConfigEditResult(status, key, List.of());
	}

	public static ConfigEditResult error(Status status, @Nullable String key, @Nullable String reasonKey) {
		return new ConfigEditResult(status, key, List.of(), reasonKey);
	}

	public enum Status { OK, UNAVAILABLE, FORBIDDEN, UNKNOWN_KEY, UNKNOWN_GROUP, UNKNOWN_PRESET, INVALID_VALUE, SAVE_FAILED }
	public record Change(String key, JsonElement before, JsonElement after, ConfigEntry.Restart restart) {}
}
