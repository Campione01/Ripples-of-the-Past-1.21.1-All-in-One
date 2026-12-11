package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates.Change;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates.State;

/**
 * The individual time speed's effects (round 38, HANDOFF-CLIENT.md): the lasting look of every body with a state this
 * client knows (TimeLook), the short start when a write lands on a body (overwrite_fx SUCCESS of the operation) and
 * the short end when the server clears the state. The look follows the rate the core's individual clock has for the
 * body (CoreClock); on a core without that clock nothing is drawn. Drawn with the overwrite effects' squares and the
 * body pass, the same with and without a shader pack; client thread only, wired through OwFx.
 */
public final class IndividualTimeFx {
    private static final IndividualTimeStates STATES = new IndividualTimeStates();

    /** A start or an end playing on one body. */
    private record Burst(int entityId, long start, boolean end, float rate, Vec3 feet, float height, float width) {}

    private static final List<Burst> BURSTS = new ArrayList<>();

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
        if (Minecraft.getInstance().level == null) {
            return;
        }
        long now = now();
        State before = STATES.of(entityId);
        Change change = STATES.accept(entityId, identity, nominalRate, active, expiresAt, now, world());
        if (change == Change.END && before != null && CoreClock.available()) {
            Entity e = Minecraft.getInstance().level.getEntity(entityId);
            if (e != null) {
                BURSTS.add(new Burst(entityId, now, true, before.rate(), e.position(), e.getBbHeight(), e.getBbWidth()));
            }
        }
    }

    /** A write of the operation landed on this body (its SUCCESS): the start, whatever rate the state brings. */
    static void written(int entityId, long now) {
        Entity e = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getEntity(entityId) : null;
        if (e == null) {
            return;
        }
        BURSTS.removeIf(b -> b.entityId() == entityId && !b.end());
        BURSTS.add(new Burst(entityId, now, false, Float.NaN, e.position(), e.getBbHeight(), e.getBbWidth()));
    }

    /** The rate the look shows for a body: the core's individual clock; NaN (nothing drawn) on a core without it. */
    static float shownRate(Entity e) {
        return CoreClock.rate(e);
    }

    static void left(int entityId) {
        STATES.forget(entityId);
    }

    static void clear() {
        STATES.clear();
        BURSTS.clear();
    }

    static void tick(long now) {
        IndividualTimeStates.Entities world = world();
        STATES.settle(now, world);
        STATES.prune(world);
        for (Iterator<Burst> it = BURSTS.iterator(); it.hasNext();) {
            Burst b = it.next();
            long age = now - b.start();
            if (age > (b.end() ? TimeLook.END_TICKS : TimeLook.START_TICKS) + 1 || age < -40) {
                it.remove();
            }
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        // the cold layer over still living bodies: renewed every tick, so it ends with the state
        for (State s : STATES.all()) {
            Entity e = level.getEntity(s.entityId());
            if (e instanceof LivingEntity && shownRate(e) <= 0F) {
                float strength = TimeLook.fadeIn(now - s.since());
                BodyPass.tint(e.getId(), now, TimeLook.ICE, TimeLook.STILL_OVERLAY * strength, strength);
            }
        }
        for (Burst b : BURSTS) {
            if (b.end() && b.rate() <= 0F) {
                float strength = TimeLook.endAlpha(now - b.start());
                if (strength > 0) {
                    BodyPass.tint(b.entityId(), now, TimeLook.ICE, TimeLook.STILL_OVERLAY * strength, strength);
                }
            }
        }
    }

    static void render(FxBatch batch, long now, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double range2 = TimeLook.RANGE * TimeLook.RANGE;
        int bodies = 0;
        float ticks = now + partialTick;
        for (State s : STATES.all()) {
            if (bodies >= TimeLook.MAX_BODIES || !batch.room()) {
                break;
            }
            Entity e = mc.level.getEntity(s.entityId());
            if (e == null || FxShapes.viewerInside(e) || e.position().distanceToSqr(cam) > range2) {
                continue;
            }
            float rate = shownRate(e);
            if (!TimeLook.shown(rate)) {
                continue;
            }
            bodies++;
            float fade = TimeLook.fadeIn(ticks - s.since());
            Vec3 feet = FxShapes.feet(e, partialTick);
            dial(batch, feet, e.getBbHeight(), e.getBbWidth(), 1F, rate, TimeLook.hand(rate, ticks),
                    fade * TimeLook.dialAlpha(rate), fade * TimeLook.HAND_ALPHA);
            if (rate <= 0F && !(e instanceof LivingEntity)) {
                motes(batch, feet, e.getBbHeight(), e.getBbWidth(), s.entityId(), fade);
            }
        }
        for (Burst b : BURSTS) {
            float age = now - b.start() + partialTick;
            Entity e = mc.level.getEntity(b.entityId());
            if (e != null && FxShapes.viewerInside(e)) {
                continue;
            }
            Vec3 feet = e != null ? FxShapes.feet(e, partialTick) : b.feet();
            float height = e != null ? e.getBbHeight() : b.height();
            float width = e != null ? e.getBbWidth() : b.width();
            if (b.end()) {
                float a = TimeLook.endAlpha(age);
                dial(batch, feet, height, width, TimeLook.endRadius(age), b.rate(), 0F, a * TimeLook.DIAL_ALPHA * 1.6F,
                        0F);
            }
            else {
                float rate = e != null ? shownRate(e) : Float.NaN;
                if (!Float.isFinite(rate)) {
                    continue;
                }
                float a = TimeLook.startAlpha(age);
                dial(batch, feet, height, width, TimeLook.startRadius(age), rate, TimeLook.startHand(rate, age),
                        a * TimeLook.DIAL_ALPHA * 2F, a * TimeLook.HAND_ALPHA * 1.4F);
            }
        }
    }

    /** Twelve pips about the waist and the hand as one brighter square with a short fading trail behind it. */
    private static void dial(FxBatch b, Vec3 feet, float height, float width, float scale, float rate, float hand,
            float dialAlpha, float handAlpha) {
        if (dialAlpha <= 0.01F && handAlpha <= 0.01F) {
            return;
        }
        int colour = TimeLook.colour(rate);
        float r = TimeLook.radius(width) * scale;
        double y = feet.y + height * 0.5;
        float pip = 1.5F * FxMath.PX;
        for (int i = 0; i < 12 && b.room(); i++) {
            double a = 2 * Math.PI * i / 12;
            b.square(feet.x + Math.sin(a) * r, y, feet.z - Math.cos(a) * r, i % 3 == 0 ? pip * 1.4F : pip, colour,
                    dialAlpha);
        }
        if (handAlpha <= 0.01F) {
            return;
        }
        // a faster body leaves a longer trail behind its hand; a slow or still one none
        int trail = rate > 1F ? Math.min(4, 1 + (int) (Math.log(rate) / Math.log(2))) : 0;
        for (int k = trail; k >= 0 && b.room(); k--) {
            double a = 2 * Math.PI * (hand - k * 0.025);
            float fade = 1F - k / (float) (trail + 1);
            b.square(feet.x + Math.sin(a) * r, y, feet.z - Math.cos(a) * r, pip * 1.6F, colour, handAlpha * fade,
                    TimeLook.ICE == colour ? 0xFFFFFF : FxShapes.WARM, pip * 0.8F);
        }
    }

    /** A still thing that is not alive: four motes hanging still about it, where its own layer cannot go. */
    private static void motes(FxBatch b, Vec3 feet, float height, float width, int seed, float fade) {
        float r = Math.max(0.3F, width * 0.6F);
        for (int i = 0; i < 4 && b.room(); i++) {
            double a = 2 * Math.PI * (i / 4.0 + (seed % 7) / 28.0);
            double y = feet.y + height * (0.25 + 0.5 * ((seed + i * 3) % 4) / 3.0);
            b.core(feet.x + Math.cos(a) * r, y, feet.z + Math.sin(a) * r, FxMath.PX, TimeLook.ICE, 0.35F * fade);
        }
    }
}
