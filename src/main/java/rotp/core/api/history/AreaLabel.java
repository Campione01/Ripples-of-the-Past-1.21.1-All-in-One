package rotp.core.api.history;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * Whose a noted place or an area write is. The core saves it with the file and hands it back unchanged, so an add-on
 * needs no list of its own.
 *
 * @param id     chosen by the add-on, new for each note and each write; a second request with the same id is refused
 * @param source the ability it belongs to
 * @param owner  the player it belongs to, see {@link AreaHistory#planUndo}; null for nobody
 * @param memo   the add-on's own small data about it, a name or a day; may be empty, never null
 */
public record AreaLabel(UUID id, ResourceLocation source, @Nullable UUID owner, CompoundTag memo) {
	public AreaLabel {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(source, "source");
		memo = memo.copy();
	}

	@Override
	public CompoundTag memo() {
		return memo.copy();
	}
}
