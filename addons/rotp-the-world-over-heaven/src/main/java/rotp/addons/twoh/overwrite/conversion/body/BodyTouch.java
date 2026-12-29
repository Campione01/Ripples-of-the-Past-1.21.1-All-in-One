package rotp.addons.twoh.overwrite.conversion.body;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What a walking block does to whoever is in its cell: the block's own code does it. Both sides, as the game lets blocks touch. */
public final class BodyTouch {
    /** As far as the game keeps away from the cells an entity merely touches, in blocks. */
    private static final double MERELY_BESIDE = 1e-5;
    /** Blocks that cannot do it away from a cell of the world. */
    private static final Set<Block> UNABLE = ConcurrentHashMap.newKeySet();

    private BodyTouch() {}

    /** The blocks of the world have just touched this entity. */
    public static void touch(Entity entity) {
        var bodies = Walkers.in(entity.level());
        if (bodies.isEmpty()) return;
        for (WalkingBody body : bodies) {
            if (body.being != entity && body.isThere() && !body.isInWorld() && entity.isAlive() && !entity.isPassengerOfSameVehicle(body.being)
                    && body.fills().intersects(entity.getBoundingBox().deflate(MERELY_BESIDE)) && !isSentBy(body.being, entity)) {
                touch(body, entity);
            }
        }
    }

    /** The bearer's own Stand, and what the two throw, shoot or drop: it starts inside the block and would never get out of it. */
    public static boolean isSentBy(LivingEntity bearer, Entity thing) {
        Entity owner = thing instanceof TraceableEntity traceable ? traceable.getOwner() : thing;
        return owner == bearer || owner instanceof StandEntity stand && stand.getUser() == bearer;
    }

    private static void touch(WalkingBody body, Entity entity) {
        BlockState block = body.block();
        FluidState fluid = block.getFluidState();
        boolean server = !entity.level().isClientSide;
        if (block.is(BlockTags.FIRE) || fluid.is(FluidTags.LAVA)) ((BodyGuest) entity).twoh$burn();
        // A cell with a fluid is never told of those in it. The game asks them for it.
        if (fluid.is(FluidTags.LAVA)) {
            if (server) entity.lavaHurt();
            entity.fallDistance *= entity.getFluidFallDistanceModifier(fluid.getFluidType());
        }
        else if (fluid.is(FluidTags.WATER) && server && entity.isOnFire()) entity.extinguishFire();
        // A plate, a button or a wire gives a signal, and there is none away from the grid.
        if (block.isSignalSource() || UNABLE.contains(block.getBlock())) return;
        BlockPos cell = body.cell();
        BodyCell.act(body, cell, entity, () -> touchInCell(body, cell, entity));
    }

    /** The block takes that cell for its place, so the entity is shifted by as much as the body is off it. */
    private static void touchInCell(WalkingBody body, BlockPos cell, Entity entity) {
        Vec3 way = Vec3.atBottomCenterOf(cell).subtract(body.being.position());
        BlockState block = body.block();
        try {
            ((BodyGuest) entity).twoh$inCell(way, cell, block, () -> block.entityInside(entity.level(), cell, entity));
        }
        catch (RuntimeException failure) {
            UNABLE.add(block.getBlock());
            LogUtils.getLogger().error("{} does nothing to those who touch it while it walks about",
                    BuiltInRegistries.BLOCK.getKey(block.getBlock()), failure);
        }
    }
}
