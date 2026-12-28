package rotp.addons.anubis.strike;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where another mind may take a body: nowhere it would fall, burn or drown. */
public final class SafeGround {
    /** A step down that nobody minds. */
    private static final double STEP_DOWN_BLOCKS = 1.25;

    private SafeGround() {}

    /** Whether the body still has ground under it after this step, and nothing there that harms it. Both sides. */
    public static boolean carries(LivingEntity body, Vec3 step) {
        Level level = body.level();
        AABB there = body.getBoundingBox().move(step.x, 0, step.z);
        AABB below = new AABB(there.minX, there.minY - STEP_DOWN_BLOCKS, there.minZ, there.maxX, there.minY, there.maxZ);
        // Water in which nobody can stand has no ground this near either.
        return !level.noCollision(body, below) && level.getBlockStates(there.minmax(below)).noneMatch(state ->
                state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.getFluidState().is(FluidTags.LAVA));
    }
}
