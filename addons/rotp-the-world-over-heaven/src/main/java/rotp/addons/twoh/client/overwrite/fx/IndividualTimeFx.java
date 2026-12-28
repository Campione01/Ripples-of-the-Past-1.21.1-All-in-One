package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealBodyTime;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates.Change;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates.State;

/**
 * The bodies whose own time runs at another rate (round 38, HANDOFF-CLIENT.md): those with a state this client knows, and
 * for a moment those whose state the server has just cleared; {@link RealBodyTime} says how they look, in either style. On a
 * core without an individual clock (CoreClock) nothing is seen. Client thread only, wired through OwFx.
 */
public final class IndividualTimeFx {
    private static final IndividualTimeStates STATES = new IndividualTimeStates();

    /** A body whose state has ended: its look goes out. */
    private record Ending(int entityId, long start, float rate) {}

    private static final List<Ending> ENDINGS = new ArrayList<>();

    private IndividualTimeFx() {}

    public static IndividualTimeStates states() {
        return STATES;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    private static IndividualTimeStates.Entities world() {
        ClientLevel level = Minecraft.getInstance().level;
        return id -> {
            Entity e = level != null ? level.getEntity(id) : null;
            return e != null && !e.isRemoved() ? e.getUUID() : null;
        };
    }

    /** rotp_twoh:individual_time_state, on the client thread. */
    public static void accept(int entityId, UUID identity, float nominalRate, boolean active, long expiresAt) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        long now = now();
        State before = STATES.of(entityId);
        Change change = STATES.accept(entityId, identity, nominalRate, active, expiresAt, now, world());
        if (change == Change.END && before != null && CoreClock.available() && level.getEntity(entityId) != null) {
            ENDINGS.add(new Ending(entityId, now, before.rate()));
        }
    }

    /** The rate the core's individual clock has for a body; NaN (nothing seen) on a core without it. */
    static float shownRate(Entity e) {
        return CoreClock.rate(e);
    }

    static void left(int entityId) {
        STATES.forget(entityId);
    }

    static void clear() {
        STATES.clear();
        ENDINGS.clear();
    }

    static void tick(long now) {
        IndividualTimeStates.Entities world = world();
        STATES.settle(now, world);
        STATES.prune(world);
        ENDINGS.removeIf(ending -> now - ending.start() > TimeLook.END_TICKS + 1 || now < ending.start() - 40);
        ClientLevel level = Minecraft.getInstance().level;
        // the realistic picture has the pale flame alone
        if (level == null || RealFx.draws(RealFx.Item.BODY_TIME)) {
            return;
        }
        // the cold layer over still living bodies: renewed every tick, so it ends with the state
        for (State s : STATES.all()) {
            Entity e = level.getEntity(s.entityId());
            if (e instanceof LivingEntity && shownRate(e) <= 0F) {
                float strength = TimeLook.fadeIn(now - s.since());
                BodyPass.tint(e.getId(), now, TimeLook.STILL_OVERLAY * strength, strength);
            }
        }
        for (Ending ending : ENDINGS) {
            float strength = ending.rate() <= 0F ? TimeLook.endAlpha(now - ending.start()) : 0F;
            if (strength > 0F) {
                BodyPass.tint(ending.entityId(), now, TimeLook.STILL_OVERLAY * strength, strength);
            }
        }
    }

    /** Something for {@link #timed} may be there. Client thread. */
    public static boolean anyShown() {
        return !STATES.all().isEmpty() || !ENDINGS.isEmpty();
    }

    /**
     * The bodies whose own time is to be seen in this frame, in no order: those with a state, coming in, and those whose state
     * has just ended, going out. Client thread.
     */
    public static List<RealBodyTime.Timed> timed(float partialTick) {
        List<RealBodyTime.Timed> out = new ArrayList<>();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return out;
        }
        float ticks = now() + partialTick;
        for (State s : STATES.all()) {
            Entity e = seen(level, s.entityId(), partialTick);
            // the core tells a client of a body that stands still, but not how fast another one goes: that the state says
            float core = e != null ? shownRate(e) : Float.NaN;
            float rate = core == 0F ? 0F : s.rate();
            if (Float.isFinite(core) && TimeLook.shown(rate)) {
                out.add(new RealBodyTime.Timed(e, rate, TimeLook.fadeIn(ticks - s.since())));
            }
        }
        for (Ending ending : ENDINGS) {
            float left = TimeLook.endAlpha(ticks - ending.start());
            Entity e = left > 0F ? seen(level, ending.entityId(), partialTick) : null;
            if (e != null && TimeLook.shown(ending.rate()) && out.stream().noneMatch(timed -> timed.body() == e)) {
                out.add(new RealBodyTime.Timed(e, ending.rate(), left));
            }
        }
        return out;
    }

    /** The body, unless it is the viewer's own in first person or too far off. */
    @Nullable
    private static Entity seen(ClientLevel level, int entityId, float partialTick) {
        Entity e = level.getEntity(entityId);
        return e == null || FxShapes.viewerInside(e)
                || e.getPosition(partialTick).distanceToSqr(FxShapes.eye()) > TimeLook.RANGE * TimeLook.RANGE ? null : e;
    }
}
