package rotp.core.api.history;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * What a whole-world session is opened with.
 *
 * @param source              the ability it belongs to
 * @param owner               the player it belongs to, if any
 * @param closeOnOwnerLogout  the core closes it when that player logs out
 * @param keptSavedData       names of world saved data (as in the data folder, without ".dat") this session never
 *                            samples or rewinds: the opening add-on's own control records. A trailing "*" matches any
 *                            ending.
 */
public record WholeWorldRequest(
		ResourceLocation source,
		@Nullable UUID owner,
		boolean closeOnOwnerLogout,
		Set<String> keptSavedData) {

	public WholeWorldRequest {
		Objects.requireNonNull(source, "source");
		keptSavedData = Set.copyOf(Objects.requireNonNull(keptSavedData, "keptSavedData"));
	}

	public static WholeWorldRequest of(ResourceLocation source, @Nullable UUID owner) {
		return new WholeWorldRequest(source, owner, owner != null, Set.of());
	}

	public WholeWorldRequest keepSavedData(String... names) {
		Set<String> kept = new LinkedHashSet<>(keptSavedData);
		for (String name : names) {
			kept.add(Objects.requireNonNull(name, "name"));
		}
		return new WholeWorldRequest(source, owner, closeOnOwnerLogout, kept);
	}

	public WholeWorldRequest withCloseOnOwnerLogout(boolean close) {
		return new WholeWorldRequest(source, owner, close, keptSavedData);
	}
}
