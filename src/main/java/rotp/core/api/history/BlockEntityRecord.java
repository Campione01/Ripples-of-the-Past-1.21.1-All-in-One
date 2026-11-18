package rotp.core.api.history;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/**
 * A block entity whose saved data differs from what a session sampled at its mark, with that sampled data.
 */
public record BlockEntityRecord(BlockPos pos, CompoundTag dataAtMark) {

	public BlockEntityRecord {
		pos = Objects.requireNonNull(pos, "pos").immutable();
		Objects.requireNonNull(dataAtMark, "dataAtMark");
	}
}
