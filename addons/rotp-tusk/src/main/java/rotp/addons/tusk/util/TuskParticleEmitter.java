package rotp.addons.tusk.util;

import javax.annotation.Nullable;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * Who made a Tusk particle, so that in another Stand's stopped time exactly the particles of a Tusk thing that may move
 * there keep moving (CavalryParticlesMixin). A particle the client makes is named by the scope it is made in; the
 * scope is its thread's own, so a particle that AsyncParticles' workers make meanwhile is not that emitter's. An impact
 * the server sends names its Stand in its y and z speeds, which the impact does not use: the packet carries them as
 * floats, so the id goes in two 16-bit halves, each exact.
 */
public final class TuskParticleEmitter {
    private static final ThreadLocal<Entity> CURRENT = new ThreadLocal<>();

    private TuskParticleEmitter() {}

    @Nullable
    public static Entity current() {
        return CURRENT.get();
    }

    /** Returns the previous emitter, to hand back to {@link #end} in a finally block. */
    @Nullable
    public static Entity begin(Entity emitter) {
        Entity previous = CURRENT.get();
        CURRENT.set(emitter);
        return previous;
    }

    public static void end(@Nullable Entity previous) {
        CURRENT.set(previous);
    }

    public static double idHigh(int id) {
        return id >>> 16;
    }

    public static double idLow(int id) {
        return id & 0xFFFF;
    }

    /** The id {@link #idHigh} and {@link #idLow} carried, after the packet's float narrowing. */
    public static int id(double high, double low) {
        return (int) Math.round(high) << 16 | (int) Math.round(low) & 0xFFFF;
    }

    /**
     * A golden impact at a point, from this Stand. Count 0 sends the speed as given: the x speed scales the burst as
     * the client's own random speed did for a count of 1, the y and z speeds are the Stand's id.
     */
    public static void sendImpact(ServerLevel level, SimpleParticleType type, Entity emitter, double x, double y,
            double z) {
        sendImpact(level, type, emitter, x, y, z, level.getRandom().nextGaussian());
    }

    /** The same with the burst's x speed (its scale above 1) given. */
    public static void sendImpact(ServerLevel level, SimpleParticleType type, Entity emitter, double x, double y,
            double z, double xSpeed) {
        level.sendParticles(type, x, y, z, 0, xSpeed, idHigh(emitter.getId()), idLow(emitter.getId()), 1.0);
    }
}
