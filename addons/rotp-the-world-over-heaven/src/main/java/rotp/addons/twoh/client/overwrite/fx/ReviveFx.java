package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.refvideo.RefAura;
import rotp.core.api.soul.SoulDescent;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The revive's own part beside core's soul descent (owner, 2026-12-17): the body's soul comes down onto it
 * (SoulDescent, begun by ReviveService; its look by ReviveDescentStyle), and once the body has landed it has the flare of
 * every write ({@link OwFx#revived}; until then nobody sees it), and the drops that still lay where it died fly back to its
 * chest along arcs, as glowing squares, when the payload names them; until then each waits as a glint where it lay.
 * The payload names the dead record, not the new body: the body is the living entity that joins the level within
 * 8 blocks of the caster in the second after the release, or the player who is coming down there.
 */
final class ReviveFx {
    private static final int MATCH_TICKS = 20;
    private static final double MATCH_RANGE = 8.0;
    /** The drops fly back over these ticks. */
    static final int DROP_TICKS = 8;
    /** A body this client found but has not seen coming down by this tick of the revive is not coming down. */
    static final int DESCENT_GRACE = 5;
    /** A waiting drop's glint, of a flying one's head. */
    static final float WAITING = 0.6F;

    private static final class Revive {
        final int casterId;
        final long start;
        final List<Vec3> drops;
        @Nullable LivingEntity body;
        Vec3 at;
        boolean sawDescent;
        long dropsFrom = -1;
        /** A player who comes back joins no level anew: they are known by coming down, and only the flare asks for them. */
        @Nullable Player player;
        boolean flared;

        Revive(int casterId, long start, List<Vec3> drops, Vec3 at) {
            this.casterId = casterId;
            this.start = start;
            this.drops = drops;
            this.at = at;
        }
    }

    private record Joined(LivingEntity entity, long at) {}

    private final List<Revive> active = new ArrayList<>();
    private final Deque<Joined> recent = new ArrayDeque<>();

    void start(int casterId, int[] dropIds, long now) {
        Minecraft mc = Minecraft.getInstance();
        Entity caster = mc.level != null ? mc.level.getEntity(casterId) : null;
        if (caster == null) {
            return;
        }
        // until the body joins, the drops fly to a point in front of the caster
        Vec3 look = caster.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        Vec3 at = caster.position().add(flat.lengthSqr() > 1e-6 ? flat.normalize().scale(1.5) : new Vec3(1.5, 0, 0));
        List<Vec3> drops = new ArrayList<>();
        for (int id : dropIds) {
            Entity drop = mc.level.getEntity(id);
            if (drop != null) {
                drops.add(drop.position());
            }
        }
        Revive r = new Revive(casterId, now, drops, at);
        active.add(r);
        // the body may have joined just before the release reached us
        for (Joined j : recent) {
            if (now - j.at() <= 6 && claim(r, j.entity())) {
                break;
            }
        }
    }

    /** A living entity joined the client level: the body of a revive still waiting for one. */
    void joined(Entity e, long now) {
        if (!(e instanceof LivingEntity living) || e instanceof StandEntity || e instanceof Player) {
            return;
        }
        recent.addLast(new Joined(living, now));
        while (recent.size() > 64) {
            recent.removeFirst();
        }
        for (Revive r : active) {
            if (r.body == null && now - r.start <= MATCH_TICKS && claim(r, living)) {
                return;
            }
        }
    }

    private boolean claim(Revive r, LivingEntity e) {
        Minecraft mc = Minecraft.getInstance();
        Entity caster = mc.level != null ? mc.level.getEntity(r.casterId) : null;
        if (caster == null || e.isRemoved() || e.distanceTo(caster) > MATCH_RANGE) {
            return false;
        }
        // no name test: the record's name is the server's wording and the client names the body in its own language;
        // nothing else joins this close to a player within a second (natural spawns keep 24 blocks away)
        for (Revive other : active) {
            if (other.body == e) {
                return false;
            }
        }
        r.body = e;
        r.at = e.position();
        return true;
    }

    void tick(long now) {
        for (Revive r : active) {
            flareOnLanding(r);
            if (r.dropsFrom >= 0) {
                continue;
            }
            LivingEntity body = r.body != null && !r.body.isRemoved() ? r.body : null;
            boolean descending = body != null && SoulDescent.isDescending(body);
            r.sawDescent |= descending;
            if (dropsSetOut(now - r.start, body != null, r.sawDescent, descending)) {
                r.dropsFrom = now;
                if (body != null) {
                    OwFx.revived(body);
                }
            }
        }
        active.removeIf(r -> r.dropsFrom >= 0 && now - r.dropsFrom > DROP_TICKS + 2 || now < r.start - 40
                || now - r.start > SoulDescent.MAX_TICKS + DESCENT_GRACE + DROP_TICKS + 2);
        recent.removeIf(j -> now - j.at() > 10);
    }

    /** For a player who comes back; a body that has joined the level has its flare as its drops set out. */
    private static void flareOnLanding(Revive r) {
        Minecraft mc = Minecraft.getInstance();
        if (r.body != null || r.flared || mc.level == null) {
            return;
        }
        if (r.player == null) {
            Entity caster = mc.level.getEntity(r.casterId);
            for (Player player : mc.level.players()) {
                if (caster != null && player != caster && player.distanceTo(caster) <= MATCH_RANGE && SoulDescent.isDescending(player)) {
                    r.player = player;
                    return;
                }
            }
        }
        else if (!SoulDescent.isDescending(r.player)) {
            r.flared = true;
            if (!r.player.isRemoved()) {
                OwFx.revived(r.player);
            }
        }
    }

    /**
     * Whether a revive's drops set out at tick {@code age} of the revive: once its body has landed (seen coming down,
     * no longer), at once for a found body that is not coming down, and when a descent of the default length would land
     * for a body this client never found (players are not matched); never later than the longest descent.
     */
    static boolean dropsSetOut(long age, boolean found, boolean sawDescent, boolean descending) {
        if (age >= SoulDescent.MAX_TICKS + DESCENT_GRACE) {
            return true;
        }
        if (descending) {
            return false;
        }
        if (found) {
            return sawDescent || age >= DESCENT_GRACE;
        }
        return age >= SoulDescent.DEFAULT_TICKS;
    }

    void clear() {
        active.clear();
        recent.clear();
    }

    void render(FxBatch b, long now, float partialTick) {
        int colour = RefAura.LITE;
        int halo = RefAura.MID;
        for (Revive r : active) {
            if (r.dropsFrom < 0) {
                // the drop left the ground with the revive: until the body lands it waits there as a glint
                for (Vec3 start : r.drops) {
                    b.glowSquare(start.x, start.y, start.z, FxMath.PX * 2, colour, halo, WAITING);
                }
                continue;
            }
            LivingEntity body = r.body != null && !r.body.isRemoved() ? r.body : null;
            Vec3 feet = body != null ? FxShapes.feet(body, partialTick) : r.at;
            Vec3 end = feet.add(0, (body != null ? body.getBbHeight() : 1.8F) * 0.55, 0);
            float k = FxMath.clamp01((now - r.dropsFrom + partialTick) / DROP_TICKS);
            for (Vec3 start : r.drops) {
                for (int tail = 0; tail < 5; tail++) {
                    float kk = Math.max(0, k - tail * 0.04F);
                    if (kk >= 1) {
                        continue;
                    }
                    Vec3 p = arc(start, end, kk);
                    b.glowSquare(p.x, p.y, p.z, FxMath.PX * (2 - tail * 0.3F), colour, halo, 0.8F - tail * 0.15F);
                }
            }
        }
    }

    /** A drop's way back to the body: from where it lay to the chest along an arc 1.6 blocks high. */
    static Vec3 arc(Vec3 start, Vec3 end, float k) {
        return start.lerp(end, k).add(0, 1.6 * Math.sin(Math.PI * k), 0);
    }
}
