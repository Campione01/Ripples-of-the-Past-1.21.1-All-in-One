package rotp.core.api.history;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block that changed since a session's mark, with the state it had at the mark.
 */
public record BlockRecord(BlockPos pos, BlockState stateAtMark) {

	public BlockRecord {
		pos = Objects.requireNonNull(pos, "pos").immutable();
		Objects.requireNonNull(stateAtMark, "stateAtMark");
	}
}
