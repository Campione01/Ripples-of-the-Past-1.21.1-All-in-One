package rotp.addons.twoh.client.overwrite.body;

import java.util.Comparator;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.overwrite.body.mixin.ParticleOrigin;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;

/** The flame, the smoke and the splinters of a walking block come from where it is, not from the middle of the cell it is in. */
public final class BodyParticles {
    /** The farthest it can have come from the cell in which the server saw it break, in blocks. */
    private static final double SEEN_LATER = 2;
    /** How often per tick the game animates a block right beside the viewer, and how far away it no longer does. */
    private static final float SPARKS_PER_TICK = 0.18F;
    private static final double SPARKS_RANGE_BLOCKS = 16;
    /** How far the block is from its cell while the particles of that are made, else null. The client's own thread. */
    @Nullable private static Vec3 aside;

    private BodyParticles() {}

    /** Whether the game would animate a block at this place in this tick, by chance. */
    static boolean areDue(Level level, Vec3 place) {
        double distance = place.distanceTo(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        return level.random.nextFloat() < SPARKS_PER_TICK * (1 - distance / SPARKS_RANGE_BLOCKS);
    }

    /** @param feet the middle of the floor of the block whose own cell this is */
    static void make(Vec3 feet, BlockPos cell, Runnable deed) {
        aside = feet.subtract(Vec3.atBottomCenterOf(cell));
        try {
            deed.run();
        }
        finally {
            aside = null;
        }
    }

    /** The server says in which cell a block has been broken: this may have been a walking one. */
    public static void splinter(ClientLevel level, BlockPos cell, BlockState block, Runnable original) {
        Vec3 middle = Vec3.atBottomCenterOf(cell);
        Walkers.in(level).stream().filter(body -> body.block().is(block.getBlock())
                        && body.being().position().closerThan(middle, SEEN_LATER))
                .min(Comparator.comparingDouble(body -> body.being().distanceToSqr(middle)))
                .ifPresentOrElse(body -> make(body.feet(1), cell, original), original);
    }

    /** A particle has just been made. */
    public static void place(Particle particle) {
        if (aside == null || !Minecraft.getInstance().isSameThread()) return;
        Vec3 at = particle.getPos().add(aside);
        particle.setPos(at.x, at.y, at.z);
        ParticleOrigin origin = (ParticleOrigin) particle;
        origin.twoh$cameFromX(at.x);
        origin.twoh$cameFromY(at.y);
        origin.twoh$cameFromZ(at.z);
    }
}
