package rotp.addons.twoh.client.canonfx;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * What a stopped time holds, and the time by which the aura of each body runs, in either style. The level's own clock runs on
 * in a stop, so without this the flame would go on burning on whoever stands still in it. Client thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class StoppedTime {
    /** A body nobody has asked for so long, in ticks, begins anew. */
    private static final double FORGOTTEN_TICKS = 200.0;
    private static final Map<Integer, HeldClock> BODIES = new HashMap<>();

    private StoppedTime() {}

    /** Not one who may move in it. */
    public static boolean holds(Entity body) {
        return TimeStopState.shouldFreezeClientEntity(body);
    }

    public static boolean holds(Level level, BlockPos pos) {
        return TimeStopState.isClientPhysicsCovered(level, new ChunkPos(pos));
    }

    /** The time by which the flame on this body runs. @param now the frame's, in ticks, with the partial tick */
    public static double now(Entity body, double now) {
        return now - BODIES.computeIfAbsent(body.getId(), id -> new HeldClock(false)).stood(now, holds(body));
    }

    static void tick(double now) {
        BODIES.values().removeIf(clock -> now - clock.lastAsked() > FORGOTTEN_TICKS || now < clock.lastAsked() - FORGOTTEN_TICKS);
    }

    static void clear() {
        BODIES.clear();
    }
}
