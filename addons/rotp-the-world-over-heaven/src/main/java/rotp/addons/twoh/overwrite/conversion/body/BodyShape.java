package rotp.addons.twoh.overwrite.conversion.body;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/**
 * How large a being is while it is a block, as large as that block says it is itself, and how that block stands. Lengths in
 * blocks. Both sides, pure.
 */
public final class BodyShape {
    /** A whole block passes where one block is missing, as the falling blocks of the game do. */
    static final double WIDEST = 0.98;
    /** Nobody is held up higher than this by a fence, although he cannot jump over it. */
    private static final double HIGHEST = 1;
    private static final double LOWEST = 0.25;
    private static final float EYE_SHARE = 0.85F;
    /** A block has four sides, so it turns with the being only when that has turned well past a corner. */
    private static final float TURNS_AT_DEGREES = 50;

    private BodyShape() {}

    /** Whether one can stand on it and runs against it. */
    public static boolean isSolid(BlockState block) {
        return !block.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    /** A door is as high as its two halves, a bed only as large as its foot. The eyes are never lower than a carpet is high. */
    public static EntityDimensions size(BlockState block) {
        AABB box = box(block);
        float width = (float) Math.min(WIDEST, Math.max(box.getXsize(), box.getZsize()));
        double height = Math.min(HIGHEST, box.maxY);
        for (Part part : WholeBlock.parts(BlockPos.ZERO, block)) {
            if (part.pos().getY() > 0) height = part.pos().getY() + Math.min(HIGHEST, box(part.state()).maxY);
        }
        return EntityDimensions.fixed(width, (float) height).withEyeHeight((float) Math.max(LOWEST, height * EYE_SHARE));
    }

    /** Fire, fluids and whatever else holds nobody up fill their whole cell. */
    private static AABB box(BlockState block) {
        VoxelShape shape = block.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) {
            VoxelShape outline = block.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (!outline.isEmpty() && outline.bounds().maxY >= LOWEST) shape = outline;
        }
        return shape.isEmpty() ? new AABB(BlockPos.ZERO) : shape.bounds();
    }

    /**
     * To which side a block has its front that turns with this being.
     *
     * @param front to which side it has it by now; null for one that has just come to it
     */
    public static Direction side(@Nullable Direction front, Entity being) {
        return front == null || Mth.degreesDifferenceAbs(front.toYRot(), being.getYRot()) > TURNS_AT_DEGREES ? being.getDirection() : front;
    }

    /** This block with its front to that side. One that looks the same all around, or up or down, stays as it is. */
    public static BlockState turned(BlockState block, Direction front) {
        Direction now = front(block);
        for (Rotation rotation : Rotation.values()) {
            if (rotation.rotate(now) == front) return block.rotate(rotation);
        }
        return block;
    }

    /** To which side it has its front now; north for one that looks the same all around. */
    static Direction front(BlockState block) {
        for (DirectionProperty facing : List.of(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING)) {
            if (block.hasProperty(facing) && block.getValue(facing).getAxis().isHorizontal()) return block.getValue(facing);
        }
        if (!block.hasProperty(BlockStateProperties.ROTATION_16)) return Direction.NORTH;
        // Signs and banners count from the south, heads from the north.
        Direction side = Direction.fromYRot(Mth.wrapDegrees(RotationSegment.convertToDegrees(block.getValue(BlockStateProperties.ROTATION_16))));
        return block.getBlock() instanceof SkullBlock ? side.getOpposite() : side;
    }
}
