package rotp.addons.twoh.overwrite.conversion.body;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.twoh.overwrite.conversion.ConversionSettling;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/**
 * How long a walking block has stood still. Then it slides into the middle of its cell, moved by the side that decides where it is,
 * and there the server settles it. Both sides, lengths in blocks.
 */
final class BodyRest {
    private static final int SLIDES_AFTER_TICKS = 10;
    private static final int SETTLES_AFTER_TICKS = 5;
    private static final int ASKS_AGAIN_AFTER_TICKS = 20;
    private static final double SLIDE_PER_TICK = 0.08;
    static final double IN_THE_MIDDLE = 0.01;
    /** Without a way down the game does not count a step as one on the ground. */
    private static final double DOWN = 0.01;
    /** A block stands on nothing lower than soul sand. */
    private static final double LOWEST_GROUND = 0.75;

    private int age = -1;
    private int stillTicks;
    private int waitTicks;
    private Vec3 at = Vec3.ZERO;
    /** The cell in which nobody lets it settle, until it has left that. */
    @Nullable private BlockPos forbidden;

    void goOn(WalkingBody body) {
        LivingEntity being = body.being;
        // Its time may stand still, and a client only moves its own player.
        if (being.tickCount == age || being.level().isClientSide && !isOwnPlayer(being)) return;
        age = being.tickCount;
        boolean still = being.position().equals(at) && isStill(body);
        at = being.position();
        if (!still) {
            stillTicks = 0;
            waitTicks = 0;
            return;
        }
        stillTicks++;
        BlockPos cell = body.cell();
        if (!cell.equals(forbidden)) forbidden = null;
        if (body.form().settled() != null || forbidden != null) return;
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        Vec3 way = new Vec3(cell.getX() + 0.5 - at.x, 0, cell.getZ() + 0.5 - at.z);
        boolean inTheMiddle = Math.abs(way.x) <= IN_THE_MIDDLE && Math.abs(way.z) <= IN_THE_MIDDLE;
        if (stillTicks < (inTheMiddle ? SETTLES_AFTER_TICKS : SLIDES_AFTER_TICKS)) return;
        if (!canRest(body, cell)) waitTicks = ASKS_AGAIN_AFTER_TICKS;
        else if (!inTheMiddle) slide(being, way);
        else if (being.level().isClientSide) waitTicks = ASKS_AGAIN_AFTER_TICKS;
        else settle(body, cell);
    }

    private static boolean isOwnPlayer(LivingEntity being) {
        return being instanceof Player player && player.isLocalPlayer();
    }

    private static boolean isStill(WalkingBody body) {
        LivingEntity being = body.being;
        return body.isThere() && being.onGround() && being.xxa == 0 && being.zza == 0 && !being.swinging && !being.isUsingItem()
                && !being.isSleeping() && !being.isPassenger() && !being.isVehicle() && BodyMining.cracks(being) < 0 && !BodyChest.isOpen(being);
    }

    private static boolean canRest(WalkingBody body, BlockPos cell) {
        Level level = body.being.level();
        VoxelShape ground = level.getBlockState(cell.below()).getCollisionShape(level, cell.below());
        if (ground.isEmpty() || ground.max(Direction.Axis.Y) < LOWEST_GROUND
                || !WalkingBody.isAt(cell, cell.getX() + 0.5, body.being.getY(), cell.getZ() + 0.5)) return false;
        for (Part part : WholeBlock.parts(cell, body.block())) {
            BlockState there = level.getBlockState(part.pos());
            if (!there.canBeReplaced() || there.hasBlockEntity() || there.is(part.state().getBlock())) return false;
        }
        return body.block().canSurvive(level, cell);
    }

    private void slide(LivingEntity being, Vec3 way) {
        // A player is moved by his own client, everybody else by the server.
        if (!(being instanceof ServerPlayer)) being.move(MoverType.SELF, way.scale(Math.min(1, SLIDE_PER_TICK / way.length())).subtract(0, DOWN, 0));
        if (being.position().equals(at)) waitTicks = ASKS_AGAIN_AFTER_TICKS;
        at = being.position();
    }

    private void settle(WalkingBody body, BlockPos cell) {
        switch (ConversionSettling.settle(body.being)) {
            case SETTLED -> {
                BodyFooting.takeAlong(body);
                BodyFooting.pushAside(body);
            }
            case OCCUPIED -> waitTicks = ASKS_AGAIN_AFTER_TICKS;
            case FORBIDDEN -> forbidden = cell;
        }
    }
}
