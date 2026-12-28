package rotp.addons.chocolatedisco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Per-wearer state, attached only for the lifetime of the current summon. */
final class GridData {
    BlockPos origin;
    Direction facing = Direction.SOUTH;
    int width = DiscoGrid.WIDTH;
    int rows = DiscoGrid.ROWS;
    boolean suppressed;
    boolean locked;
    boolean economy;
    int cell;
    int trackedId = -1;
    boolean anchored;
    boolean selecting;
    long selectionTime = -100;
    long pressTime = -100;
    int source = -1;
    int destination = -1;
    long flashTime = -100;
}
