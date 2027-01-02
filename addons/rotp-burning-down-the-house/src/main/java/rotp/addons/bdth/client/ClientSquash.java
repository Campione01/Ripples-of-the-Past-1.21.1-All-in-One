package rotp.addons.bdth.client;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;

/** The client's squeeze state per entity: flattening along the crack normal, then expanding back. */
public final class ClientSquash {
    private static final float MIN_THICKNESS = 0.05F;
    private static final int SAFETY_TIMEOUT = 60;
    private static final Map<Integer, State> STATES = new HashMap<>();
    private static int clientTicks;

    private ClientSquash() {}

    public static void start(int entityId, int normalX, int normalZ, int duration, boolean squashing) {
        STATES.put(entityId, new State(clientTicks, duration, squashing, normalX, normalZ));
    }

    @Nullable
    public static State get(int entityId) {
        return STATES.get(entityId);
    }

    static void tick(boolean paused) {
        if (!paused) {
            tick();
        }
    }

    public static void tick() {
        ++clientTicks;
        Iterator<State> it = STATES.values().iterator();
        while (it.hasNext()) {
            State state = it.next();
            int age = clientTicks - state.startTick;
            if (state.squashing ? age > state.duration + SAFETY_TIMEOUT : age > state.duration) {
                it.remove();
            }
        }
    }

    public static void clear() {
        STATES.clear();
        clientTicks = 0;
    }

    public static final class State {
        final int startTick;
        final int duration;
        final boolean squashing;
        public final int normalX;
        public final int normalZ;

        State(int startTick, int duration, boolean squashing, int normalX, int normalZ) {
            this.startTick = startTick;
            this.duration = Math.max(duration, 1);
            this.squashing = squashing;
            this.normalX = normalX;
            this.normalZ = normalZ;
        }

        float progress(float partialTick) {
            return Mth.clamp((clientTicks + partialTick - startTick) / duration, 0.0F, 1.0F);
        }

        public float thickness(float partialTick) {
            float t = progress(partialTick);
            float eased = t * t * (3.0F - 2.0F * t);
            return squashing ? Mth.lerp(eased, 1.0F, MIN_THICKNESS) : Mth.lerp(eased, MIN_THICKNESS, 1.0F);
        }
    }
}
