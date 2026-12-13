package rotp.core.api.overwrite;

import net.minecraft.nbt.CompoundTag;

/**
 * Opaque server-only undo data. The provider owns its format and migrations. The host stores
 * the version and bytes even if the handler is temporarily unavailable.
 */
public record Receipt(int version, CompoundTag data) implements OverwriteProvider.ApplyResult {
	public Receipt {
		if (version < 1) throw new IllegalArgumentException("Invalid receipt version");
		data = data.copy();
	}

	@Override public CompoundTag data() { return data.copy(); }
}
