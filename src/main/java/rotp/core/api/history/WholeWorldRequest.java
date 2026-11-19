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
 * @param range               which chunks, with what stands in them, a rewind of this session puts back
 */
public record WholeWorldRequest(
		ResourceLocation source,
		@Nullable UUID owner,
		boolean closeOnOwnerLogout,
		Set<String> keptSavedData,
		Range range) {

	/**
	 * How far a rewind reaches into the levels. Players, day time, weather, level attachments and world saved data
	 * belong to the world as a whole and go back under either.
	 */
	public enum Range {
		/** Every chunk that was loaded at some time since the mark. */
		ALL_LOADED,
		/**
		 * Only chunks a player has had in his view at some time since the mark, the mark's tick included; nothing else
		 * is recorded. A chunk that was loaded with no player near (the spawn chunks, a forced chunk, a mod's chunk
		 * loader) is left as it is, with its blocks, block entities and entities. Once a player has it in view it is
		 * sampled, and from then on a rewind puts it back to what it held at that first sight, not at the mark.
		 */
		NEAR_PLAYERS
	}

	public WholeWorldRequest {
		Objects.requireNonNull(source, "source");
		keptSavedData = Set.copyOf(Objects.requireNonNull(keptSavedData, "keptSavedData"));
		Objects.requireNonNull(range, "range");
	}

	public static WholeWorldRequest of(ResourceLocation source, @Nullable UUID owner) {
		return new WholeWorldRequest(source, owner, owner != null, Set.of(), Range.ALL_LOADED);
	}

	public WholeWorldRequest keepSavedData(String... names) {
		Set<String> kept = new LinkedHashSet<>(keptSavedData);
		for (String name : names) {
			kept.add(Objects.requireNonNull(name, "name"));
		}
		return new WholeWorldRequest(source, owner, closeOnOwnerLogout, kept, range);
	}

	public WholeWorldRequest withCloseOnOwnerLogout(boolean close) {
		return new WholeWorldRequest(source, owner, close, keptSavedData, range);
	}

	public WholeWorldRequest withRange(Range reach) {
		return new WholeWorldRequest(source, owner, closeOnOwnerLogout, keptSavedData, reach);
	}
}
