package rotp.addons.twoh.client.overwrite.line;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** What the lines are about, as far as a view has to find it in the world. */
public sealed interface LineTarget {
    /** What a press or a look has met; null for nothing. */
    @Nullable
    static LineTarget of(@Nullable HitResult hit) {
        return switch (hit) {
            case EntityHitResult on -> new Being(on.getEntity().getId(), on.getLocation().subtract(on.getEntity().position()));
            case BlockHitResult on when on.getType() == HitResult.Type.BLOCK ->
                    new Blocks(on.getBlockPos(), on.getDirection(), List.of(on.getBlockPos()));
            case null, default -> null;
        };
    }

    /** Whether it is the same thing in the world, wherever on it he touched it. */
    default boolean isSame(LineTarget other) {
        return switch (this) {
            case Being being -> other instanceof Being b && b.entityId() == being.entityId();
            case Blocks blocks -> other instanceof Blocks b && (blocks.cells().contains(b.pos()) || b.pos().equals(blocks.pos()));
            case Place place -> other instanceof Place;
            case Oneself oneself -> other instanceof Oneself;
        };
    }

    /**
     * Anything that has an entity: a being, a thing lying about, an arrow.
     *
     * @param entityId its network id
     * @param touched  where it was touched, from its position (its feet); null when that is not known
     */
    record Being(int entityId, @Nullable Vec3 touched) implements LineTarget {}

    /**
     * A block, or a patch of them.
     *
     * @param pos   the one that was touched
     * @param face  the side that was touched
     * @param cells every cell a write would reach now, {@code pos} among them
     */
    record Blocks(BlockPos pos, Direction face, List<BlockPos> cells) implements LineTarget {
        public Blocks {
            pos = pos.immutable();
            cells = cells.stream().map(BlockPos::immutable).toList();
        }
    }

    /** The place he stands in: the sky, the weather, the laws that hold there. */
    record Place() implements LineTarget {}

    record Oneself() implements LineTarget {}
}
