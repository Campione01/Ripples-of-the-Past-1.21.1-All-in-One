package rotp.addons.kingcrimson.client;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.kingcrimson.state.KingCrimsonEraseOutsideRules;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What KingCrimsonEraseOutsideView's door to the particle engine knows between two client ticks. AsyncParticles makes
 * and adds particles on its worker threads too. A worker still checking an old source must spend that tick's
 * allowance, even after the client has opened the door for the next tick.
 */
final class KingCrimsonEraseOutsideDoor {
    private final ThreadLocal<ParticleOptions> creating = new ThreadLocal<>();
    @Nullable
    private volatile Tick tick;

    private record Tick(List<AABB> sources, KingCrimsonEraseOutsideRules.Budget budget) {}

    /** The client tick in an erase of the local player: this tick's sources, and a full allowance. */
    void open(List<AABB> tickSources) {
        tick = new Tick(List.copyOf(tickSources), new KingCrimsonEraseOutsideRules.Budget());
    }

    void close() {
        tick = null;
    }

    boolean isOpen() {
        return tick != null;
    }

    /** The kind of particle this thread is making now, or null when it is done making it. */
    void creating(@Nullable ParticleOptions kind) {
        creating.set(kind);
    }

    @Nullable
    ParticleOptions creating() {
        return creating.get();
    }

    boolean hasLeft() {
        Tick current = tick;
        return current != null && current.budget().hasLeft();
    }

    /** Whether a particle at this point is a skill at work: by a source, within the allowance, of which it takes one. */
    boolean letsIn(Vec3 at) {
        Tick current = tick;
        if (current == null) {
            return false;
        }
        for (AABB source : current.sources()) {
            if (source.contains(at)) {
                return current.budget().take();
            }
        }
        return false;
    }
}
