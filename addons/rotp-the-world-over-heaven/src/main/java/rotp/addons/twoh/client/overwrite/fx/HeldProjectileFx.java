package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.HeldClock;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealHeldShots;
import rotp.addons.twoh.net.ProjectileReleasePayloads;
import rotp.core.client.util.functions.ClientUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/**
 * The projectiles The World Over Heaven holds in the air and lets go (rotp_twoh:projectile_release_fx): where each hangs, the
 * points its flight has passed since its release, by the server's vector until this client has it, and how far each has
 * faded. {@link RealHeldShots} says how they look, in either style. Each entity is matched by its id and UUID in the level
 * of the message and looked up again every frame, so nothing here keeps an entity or a level. Render thread only.
 */
final class HeldProjectileFx {
    private static final long NONE = Long.MIN_VALUE;
    private static final double DRAW_RANGE_SQR = 96 * 96;
    /** A projectile this near to where its trail ended still has it, in blocks. */
    private static final double TOUCHES = 0.5;

    private static final class Hold {
        final int id;
        final UUID uuid;
        final double ox;
        final double oy;
        final double oz;
        final long start;
        /** It stands while a stopped time holds the thing. */
        final HeldClock clock = new HeldClock(true);
        long clearedAt = NONE;
        long burstAt = NONE;
        boolean seen;
        /** The player himself can let it go. */
        boolean his;
        /** For {@link RealHeldShots}: {@link HeldProjectileFx#above}, as it was when the thing was last here. */
        double above;
        /** From its middle to that of its shaft, as it was then. */
        Vec3 toShaft = Vec3.ZERO;

        Hold(int id, UUID uuid, double ox, double oy, double oz, long start) {
            this.id = id;
            this.uuid = uuid;
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
            this.start = start;
        }
    }

    private static final class Trail {
        final int id;
        final UUID uuid;
        final double ox;
        final double oy;
        final double oz;
        final double vx;
        final double vy;
        final double vz;
        final long start;
        /** As a hold's, but also of what is let go in the stop: it does not fly before time runs on. */
        final HeldClock clock = new HeldClock(false);
        final double[] points = new double[TimeVisualMath.TRAIL_POINTS * 3];
        int count;
        int next;
        long endedAt = NONE;
        boolean seen;
        /** As a hold's. */
        double above;

        Trail(int id, UUID uuid, double ox, double oy, double oz, double vx, double vy, double vz, long start) {
            this.id = id;
            this.uuid = uuid;
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.start = start;
            push(ox, oy, oz);
        }

        void push(double x, double y, double z) {
            int o = next * 3;
            points[o] = x;
            points[o + 1] = y;
            points[o + 2] = z;
            next = (next + 1) % TimeVisualMath.TRAIL_POINTS;
            count = Math.min(count + 1, TimeVisualMath.TRAIL_POINTS);
        }

        /** The {@code i}-th point kept, oldest first. */
        double point(int i, int axis) {
            int at = Math.floorMod(next - count + i, TimeVisualMath.TRAIL_POINTS);
            return points[at * 3 + axis];
        }

        Vec3 place(int i) {
            return new Vec3(point(i, 0), point(i, 1), point(i, 2));
        }
    }

    private final List<Hold> holds = new ArrayList<>();
    private final List<Trail> trails = new ArrayList<>();
    private HeldShots his = HeldShots.NONE;
    /** The level's time as the trails last went on. */
    private long trailedAt = NONE;

    HeldProjectileFx() {
        RealHeldShots.INSTANCE.from(this::shots);
    }

    // ---------------------------------------------------------------------------------------------- messages
    /** One message for one entity, already checked to belong to the client's level. */
    void accept(ProjectileReleasePayloads.Fx fx, @Nullable Entity entity, long now) {
        Hold hold = hold(fx.entityId(), fx.entityUuid());
        switch (fx.phase()) {
            case HELD -> {
                if (hold != null && hold.burstAt == NONE) {
                    hold.clearedAt = NONE;
                    hold.his = fx.yours();
                    return;
                }
                if (hold != null) {
                    holds.remove(hold);
                }
                if (holds.size() >= TimeVisualMath.MAX_HOLDS) {
                    holds.remove(0);
                }
                Hold fresh = new Hold(fx.entityId(), fx.entityUuid(), fx.origin().x, centreY(fx.origin().y, entity),
                        fx.origin().z, now);
                fresh.seen = entity != null;
                fresh.his = fx.yours();
                holds.add(fresh);
            }
            case RELEASED -> {
                if (hold != null) {
                    hold.burstAt = now;
                }
                for (Trail old : trails) {
                    if (old.id == fx.entityId() && old.uuid.equals(fx.entityUuid()) && old.endedAt == NONE) {
                        old.endedAt = now;
                    }
                }
                if (trails.size() >= TimeVisualMath.MAX_TRAILS) {
                    trails.remove(0);
                }
                Trail trail = new Trail(fx.entityId(), fx.entityUuid(), fx.origin().x, centreY(fx.origin().y, entity),
                        fx.origin().z, fx.velocity().x, fx.velocity().y, fx.velocity().z, now);
                trail.seen = entity != null;
                trails.add(trail);
            }
            case CLEARED -> {
                if (hold != null && hold.burstAt == NONE && hold.clearedAt == NONE) {
                    hold.clearedAt = now;
                }
            }
        }
    }

    private static double centreY(double feetY, @Nullable Entity entity) {
        return feetY + (entity != null ? entity.getBbHeight() * 0.5 : 0.125);
    }

    @Nullable
    private Hold hold(int id, UUID uuid) {
        for (Hold h : holds) {
            if (h.id == id && h.uuid.equals(uuid)) {
                return h;
            }
        }
        return null;
    }

    /** The entity left this client (removed, or no longer tracked): its hold goes at once, its trail fades. */
    void left(int id, UUID uuid, long now) {
        holds.removeIf(h -> h.id == id && h.uuid.equals(uuid) && h.burstAt == NONE);
        for (Trail t : trails) {
            if (t.id == id && t.uuid.equals(uuid) && t.endedAt == NONE) {
                t.endedAt = now;
            }
        }
    }

    void clear() {
        holds.clear();
        trails.clear();
        trailedAt = NONE;
        his = HeldShots.NONE;
    }

    /** Those the player can let go himself, as of the last tick. */
    HeldShots his() {
        return his;
    }

    boolean idle() {
        return holds.isEmpty() && trails.isEmpty();
    }

    @Nullable
    private static Entity entity(ClientLevel level, int id, UUID uuid) {
        Entity e = level.getEntity(id);
        return e != null && !e.isRemoved() && uuid.equals(e.getUUID()) ? e : null;
    }

    // ---------------------------------------------------------------------------------------------- ticks
    void tick(ClientLevel level, long now) {
        his = HeldShots.NONE;
        for (Iterator<Hold> it = holds.iterator(); it.hasNext();) {
            Hold h = it.next();
            if (h.burstAt != NONE) {
                if (now - h.burstAt > TimeVisualMath.LEFT_BEHIND_TICKS || now < h.burstAt) {
                    it.remove();
                }
                continue;
            }
            if (h.clearedAt != NONE && (now - h.clearedAt > TimeVisualMath.HOLD_FADE_TICKS || now < h.clearedAt)) {
                it.remove();
                continue;
            }
            Entity e = entity(level, h.id, h.uuid);
            if (e != null) {
                h.seen = true;
                if (h.his && h.clearedAt == NONE) {
                    his = his.with(e);
                }
            }
            else if (h.seen || now - h.start > TimeVisualMath.UNSEEN_TICKS || now < h.start) {
                it.remove();
            }
        }
        if (now == trailedAt) {
            // the level's time stands: nothing in it has moved, and nothing is stuck for that
            return;
        }
        trailedAt = now;
        for (Iterator<Trail> it = trails.iterator(); it.hasNext();) {
            Trail t = it.next();
            if (t.endedAt != NONE) {
                if (now - t.endedAt > TimeVisualMath.TRAIL_FADE_TICKS || now < t.endedAt) {
                    it.remove();
                }
                continue;
            }
            boolean held = held(entity(level, t.id, t.uuid));
            double age = now - t.start - t.clock.stood(now, held);
            if (held) {
                // it hangs in the stopped time and is not stuck
                continue;
            }
            if (age > TimeVisualMath.TRAIL_TICKS || age < 0) {
                t.endedAt = now;
                continue;
            }
            Entity e = entity(level, t.id, t.uuid);
            if (e != null) {
                t.seen = true;
                double x = e.getX(), y = e.getY() + e.getBbHeight() * 0.5, z = e.getZ();
                int last = t.count - 1;
                double dx = x - t.point(last, 0), dy = y - t.point(last, 1), dz = z - t.point(last, 2);
                t.push(x, y, z);
                if (age > 1 && dx * dx + dy * dy + dz * dz < 1.0E-4) {
                    // stuck where it hit
                    t.endedAt = now;
                }
            }
            else if (t.seen || age > TimeVisualMath.TRAIL_BLIND_TICKS) {
                t.endedAt = now;
            }
            else {
                t.push(t.ox + t.vx * age, t.oy + t.vy * age, t.oz + t.vz * age);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- what is to be seen
    /** What {@link RealHeldShots} has to show in this frame. */
    private List<RealHeldShots.Shot> shots(float partialTick) {
        List<RealHeldShots.Shot> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || idle()) {
            return out;
        }
        long now = mc.level.getGameTime();
        Vec3 eye = FxShapes.eye();
        for (Hold h : holds) {
            double exact = now + (double) partialTick;
            float age = (float) (exact - h.start - h.clock.stood(exact, held(entity(mc.level, h.id, h.uuid))));
            Entity e = h.burstAt == NONE ? entity(mc.level, h.id, h.uuid) : null;
            h.above = above(entity(mc.level, h.id, h.uuid), h.above);
            Vec3 at = (e != null ? middle(e) : new Vec3(h.ox, h.oy, h.oz)).subtract(0, h.above, 0);
            float much = h.burstAt != NONE ? TimeVisualMath.leftBehind(now - h.burstAt + partialTick)
                    : h.clearedAt != NONE ? TimeVisualMath.holdFade(now - h.clearedAt + partialTick) : 1F;
            if (much > 0.01F && at.distanceToSqr(eye) <= DRAW_RANGE_SQR) {
                Vec3 heading = e != null ? WritePlace.heading(e) : null;
                if (heading != null) {
                    h.toShaft = heading.scale(-WritePlace.setBack(e));
                }
                out.add(new RealHeldShots.Shot(at, heading, e != null ? tail(e) : 0F, much, age, h.id, List.of(), h.burstAt != NONE,
                        at.add(h.toShaft), false));
            }
        }
        for (Trail t : trails) {
            float much = t.endedAt != NONE ? TimeVisualMath.trailFade(now - t.endedAt + partialTick) : 1F;
            Entity e = t.endedAt == NONE ? entity(mc.level, t.id, t.uuid) : null;
            t.above = above(entity(mc.level, t.id, t.uuid), t.above);
            Vec3 at = (e != null ? middle(e) : t.place(t.count - 1)).subtract(0, t.above, 0);
            // a flying one's newest point lies ahead of where it is drawn between two ticks
            int points = TimeVisualMath.trailPoints(t.count, e != null);
            List<Vec3> trail = new ArrayList<>(points);
            for (int i = 0; i < points; i++) {
                trail.add(t.place(i).subtract(0, t.above, 0));
            }
            if (much <= 0.01F || at.distanceToSqr(eye) > DRAW_RANGE_SQR * 4 || at.distanceToSqr(trail.getFirst()) < 1.0E-4) {
                continue;
            }
            Vec3 flies = at.subtract(trail.getLast());
            Vec3 heading = flies.lengthSqr() > 1.0E-6 ? flies.normalize() : at.subtract(trail.getFirst()).normalize();
            Entity there = entity(mc.level, t.id, t.uuid);
            boolean loose = t.endedAt != NONE
                    && (there == null || middle(there).distanceToSqr(t.place(t.count - 1)) > TOUCHES * TOUCHES);
            double exact = now + (double) partialTick;
            float age = (float) (exact - t.start - t.clock.stood(exact, held(there)));
            out.add(new RealHeldShots.Shot(at, heading, e != null ? tail(e) : 0F, much, age, t.id, trail, false,
                    there != null ? at.subtract(heading.scale(WritePlace.setBack(there))) : at, loose));
        }
        return out;
    }

    private static boolean held(@Nullable Entity e) {
        return e != null && StoppedTime.holds(e);
    }

    private static Vec3 middle(Entity e) {
        return e.getPosition(ClientUtil.partialTick(e)).add(0, e.getBbHeight() * 0.5, 0);
    }

    /** {@link WritePlace#above}, or {@code last} when it is gone. */
    private static double above(@Nullable Entity e, double last) {
        return e == null ? last : WritePlace.above(e);
    }

    /** An arrow's or a knife's shaft reaches farther back than its box, which is half a block wide. */
    private static float tail(Entity e) {
        return e instanceof AbstractArrow ? 0.42F : e.getBbWidth() * 0.5F;
    }
}
