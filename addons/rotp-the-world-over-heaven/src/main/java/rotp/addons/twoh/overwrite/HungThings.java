package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PaintingVariantTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariant;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.mixin.HangingEntityInvoker;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

/** A painting or a frame falls off after a few seconds where no block holds it, so a new one looks for a block. Server thread. */
public final class HungThings {
    /** How far from its place a new one may hang, in blocks. */
    public static final int REACH_BLOCKS = 3;

    private HungThings() {}

    /** What is gone as soon as the new thing is there: it holds nothing and is in nobody's way. */
    public record Gone(Set<BlockPos> cells, @Nullable Entity thing) {
        public static final Gone NOTHING = new Gone(Set.of(), null);
    }

    public static boolean hangs(ServerLevel level, EntityType<?> type) {
        return EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), level) instanceof HangingEntity;
    }

    /**
     * A new thing of a kind that {@link #hangs}, not in the world yet: at {@code place}, or at the nearest cell that is open to it.
     *
     * @param facing where it looks to, if a block holds it that way
     * @param reach  how far from the place it may hang, in blocks; 0 for nowhere else
     * @return null when nothing there holds it
     */
    @Nullable
    public static HangingEntity hang(ServerLevel level, EntityType<?> type, BlockPos place, Direction facing, int reach, Gone gone) {
        return type.create(level) instanceof HangingEntity thing && hang(level, thing, place, facing, reach, gone, true) ? thing : null;
    }

    /**
     * Puts one that comes from another level, and is not in this one yet, at {@code place} or at the nearest cell that is open to it.
     * It keeps its picture.
     *
     * @return whether a block holds it there
     */
    public static boolean hangAgain(ServerLevel level, HangingEntity thing, BlockPos place) {
        return hang(level, thing, place, thing.getDirection(), REACH_BLOCKS, Gone.NOTHING, false);
    }

    private static boolean hang(ServerLevel level, HangingEntity thing, BlockPos place, Direction facing, int reach, Gone gone,
            boolean anyPicture) {
        var hung = new AtomicBoolean();
        BlockPos.breadthFirstTraversal(place, reach, Integer.MAX_VALUE, (cell, next) -> Direction.stream().map(cell::relative).forEach(next),
                cell -> {
                    if (hung.get() || !cell.equals(place) && !isOpen(level, cell, gone)) return false;
                    hung.set(turn(level, thing, cell, facing, gone, anyPicture));
                    return true;
                });
        return hung.get();
    }

    private static boolean isOpen(ServerLevel level, BlockPos cell, Gone gone) {
        return gone.cells().contains(cell) || PositionLanding.chunksReady(level, new AABB(cell))
                && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    /** Puts it into this cell and turns it so that a block holds it. */
    private static boolean turn(ServerLevel level, HangingEntity thing, BlockPos cell, Direction facing, Gone gone, boolean anyPicture) {
        var sides = new LinkedHashSet<Direction>();
        sides.add(facing);
        Direction.Plane.HORIZONTAL.forEach(sides::add);
        Direction.Plane.VERTICAL.forEach(sides::add);
        // Only a frame lies on the floor or hangs from the ceiling.
        if (!(thing instanceof ItemFrame)) sides.removeIf(side -> side.getAxis().isVertical());
        thing.setPos(Vec3.atCenterOf(cell));
        for (var side : sides) {
            var wall = cell.relative(side.getOpposite());
            if (!PositionLanding.chunksReady(level, new AABB(wall)) || !holds(level, wall, side, gone)) continue;
            ((HangingEntityInvoker) thing).rotpTwoh$setDirection(side);
            if (anyPicture && thing instanceof Painting painting ? choosePicture(level, painting, gone) : hasRoom(level, thing, gone)) return true;
        }
        return false;
    }

    /** The largest picture that has room there, as when somebody hangs a painting. */
    private static boolean choosePicture(ServerLevel level, Painting painting, Gone gone) {
        var pictures = new ArrayList<Holder<PaintingVariant>>();
        level.registryAccess().registryOrThrow(Registries.PAINTING_VARIANT).getTagOrEmpty(PaintingVariantTags.PLACEABLE).forEach(pictures::add);
        Util.shuffle(pictures, level.random);
        pictures.sort(Comparator.comparingInt(picture -> -picture.value().area()));
        for (var picture : pictures) {
            painting.setVariant(picture);
            if (hasRoom(level, painting, gone)) return true;
        }
        return false;
    }

    /** As {@link HangingEntity#survives}, but in the world as it will be without {@code gone}. */
    private static boolean hasRoom(ServerLevel level, HangingEntity thing, Gone gone) {
        var box = thing.getBoundingBox();
        var side = thing.getDirection();
        var wall = box.move(side.step().mul(-0.5F)).deflate(1.0E-7);
        if (!PositionLanding.chunksReady(level, box.minmax(wall)) || !level.getWorldBorder().isWithinBounds(box)
                || !BlockPos.betweenClosedStream(wall).allMatch(cell -> holds(level, cell, side, gone))
                || !level.getEntities(thing, box, other -> other != gone.thing()
                        && (other instanceof HangingEntity || other.canBeCollidedWith())).isEmpty()) {
            return false;
        }
        var blocks = new BlockCollisions<BlockPos>(level, thing, box, false, (cell, shape) -> cell);
        while (blocks.hasNext()) {
            if (!gone.cells().contains(blocks.next())) return false;
        }
        return true;
    }

    private static boolean holds(ServerLevel level, BlockPos wall, Direction side, Gone gone) {
        var state = level.getBlockState(wall);
        return !gone.cells().contains(wall) && (state.isSolid() || side.getAxis().isHorizontal() && DiodeBlock.isDiode(state));
    }
}
