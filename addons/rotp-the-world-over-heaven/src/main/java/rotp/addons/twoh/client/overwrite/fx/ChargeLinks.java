package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwState;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The charge link (frontend brief 8, gate sheet 01): from the Stand's fists a chain of 2/16-block squares on a shallow
 * arc to each target within 32 blocks, at most 8, growing with the charge; gold with warm-white dashes flowing to the
 * target and a star of the target's group colour at its head. Ready: white-cored, a little thicker, the target ringed at
 * the chest and breathing at the feet. Interrupted: the chain falls in pieces, greys and is gone in 10 ticks.
 * The caster's own client reads the hold from his charge ring; others from the payload (or the fallback growth).
 */
final class ChargeLinks {
    record Target(int entityId, @Nullable Vec3 point, int groupRgb) {}

    private static final class LinkSet {
        final int casterId;
        final long start;
        final int requiredTicks;
        final int heldTicks;
        final List<Target> targets;
        long endedAt = Long.MIN_VALUE;
        boolean broken;
        /** At the break the chain's squares are frozen where they were, per target. */
        List<Vec3[]> frozen = List.of();

        LinkSet(int casterId, long start, int requiredTicks, int heldTicks, List<Target> targets) {
            this.casterId = casterId;
            this.start = start;
            this.requiredTicks = requiredTicks;
            this.heldTicks = heldTicks;
            this.targets = targets;
        }
    }

    private final Map<Integer, LinkSet> sets = new HashMap<>();

    void start(int casterId, List<Target> targets, int requiredTicks, int heldTicks, long now) {
        sets.put(casterId, new LinkSet(casterId, now, requiredTicks, heldTicks, List.copyOf(targets)));
    }

    /** The charge released: the links go at once, the release effects take over. */
    void released(int casterId) {
        sets.remove(casterId);
    }

    /** The charge ended without a release (cancelled, short of souls, target lost): the links fade. */
    void ended(int casterId, long now) {
        LinkSet set = sets.get(casterId);
        if (set != null && set.endedAt == Long.MIN_VALUE) {
            set.endedAt = now;
        }
    }

    /** The charge was interrupted: the chain breaks where it is. */
    void broken(int casterId, long now, float partialTick) {
        LinkSet set = sets.get(casterId);
        if (set == null || set.broken) {
            return;
        }
        List<Vec3[]> frozen = new ArrayList<>();
        Entity caster = level(casterId);
        if (caster != null) {
            Vec3[] fists = FxShapes.fists(caster, partialTick);
            int drawn = 0;
            for (Target t : set.targets) {
                Vec3 to = targetPoint(t, partialTick);
                if (to == null || drawn >= FxMath.MAX_LINKS || to.distanceTo(caster.position()) > FxMath.LINK_RANGE) {
                    continue;
                }
                Vec3 from = fists[drawn % 2];
                float progress = progress(set, now, partialTick);
                frozen.add(chain(from, to, progress));
                drawn++;
            }
        }
        set.broken = true;
        set.endedAt = now;
        set.frozen = frozen;
    }

    void clear() {
        sets.clear();
    }

    void tick(long now) {
        for (Iterator<LinkSet> it = sets.values().iterator(); it.hasNext();) {
            LinkSet set = it.next();
            long life = set.broken ? FxMath.LINK_BREAK_TICKS : FxMath.LINK_FADE_TICKS;
            boolean over = set.endedAt != Long.MIN_VALUE && now - set.endedAt > life;
            // a charge the server never closed (the caster went out of tracking) is dropped after a minute
            if (over || now - set.start > 1200 || now < set.start - 40) {
                it.remove();
            }
        }
    }

    @Nullable
    private static Entity level(int id) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getEntity(id) : null;
    }

    @Nullable
    private static Vec3 targetPoint(Target t, float partialTick) {
        if (t.entityId() >= 0) {
            Entity e = level(t.entityId());
            if (e != null) {
                return FxShapes.chest(e, partialTick);
            }
        }
        return t.point();
    }

    private static boolean own(int casterId) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == casterId;
    }

    private static float progress(LinkSet set, long now, float partialTick) {
        if (own(set.casterId)) {
            OwModel.Charge charge = OwState.charge();
            if (charge != null) {
                return charge.progress(now, partialTick);
            }
        }
        return FxMath.linkProgress(Math.max(0, now - set.start) + partialTick, set.heldTicks, set.requiredTicks);
    }

    /** Ready shows only when the hold is known: the caster's own ring, or the payload's hold time. */
    private static boolean ready(LinkSet set, long now, float partialTick) {
        if (own(set.casterId)) {
            OwModel.Charge charge = OwState.charge();
            return charge != null && charge.affordable() && charge.progress(now, partialTick) >= 1F;
        }
        return set.requiredTicks > 0 && progress(set, now, partialTick) >= 1F;
    }

    /** The squares of a full link from {@code a} to {@code b}, of which {@code progress} is drawn. */
    private static Vec3[] chain(Vec3 a, Vec3 b, float progress) {
        double length = a.distanceTo(b);
        int n = FxMath.linkSquares(length);
        double bow = FxMath.linkBow(length);
        int head = FxMath.linkHead(n, progress);
        Vec3[] pts = new Vec3[head + 1];
        for (int i = 0; i <= head; i++) {
            Vec3 p = a.lerp(b, (double) i / n);
            pts[i] = p.add(0, FxMath.arcLift(i, n, bow), 0);
        }
        return pts;
    }

    void render(FxBatch b, long now, float partialTick) {
        for (LinkSet set : sets.values()) {
            float t = now - set.start + partialTick;
            if (set.broken) {
                renderBroken(b, set, now - set.endedAt + partialTick);
                continue;
            }
            Entity caster = level(set.casterId);
            if (caster == null) {
                continue;
            }
            float fade = set.endedAt == Long.MIN_VALUE ? 1F
                    : FxMath.clamp01(1 - (now - set.endedAt + partialTick) / FxMath.LINK_FADE_TICKS);
            float progress = progress(set, now, partialTick);
            boolean ready = ready(set, now, partialTick) && set.endedAt == Long.MIN_VALUE;
            Vec3[] fists = FxShapes.fists(caster, partialTick);
            int drawn = 0;
            for (Target target : set.targets) {
                Vec3 to = targetPoint(target, partialTick);
                if (to == null || drawn >= FxMath.MAX_LINKS || to.distanceTo(caster.position()) > FxMath.LINK_RANGE) {
                    continue;
                }
                Vec3 from = fists[drawn % 2];
                drawn++;
                Vec3[] pts = chain(from, to, ready ? 1F : progress);
                int n = FxMath.linkSquares(from.distanceTo(to));
                for (int i = 0; i < pts.length && b.room(); i++) {
                    Vec3 p = pts[i];
                    if (ready) {
                        b.square(p.x, p.y, p.z, 2.5F * FxMath.PX, FxShapes.GOLD, fade, FxShapes.WHITE, FxMath.PX);
                    }
                    else if (FxMath.dash(i, t)) {
                        b.square(p.x, p.y, p.z, 2 * FxMath.PX, FxShapes.GOLD, fade, FxShapes.WARM, FxMath.PX);
                    }
                    else {
                        b.square(p.x, p.y, p.z, 2 * FxMath.PX, FxShapes.GOLD, fade);
                    }
                }
                if (!ready && pts.length - 1 < n) {
                    Vec3 head = pts[pts.length - 1];
                    b.star(head.x, head.y, head.z, 2.5F * FxMath.PX, FxShapes.WHITE, target.groupRgb(), fade);
                }
                if (ready) {
                    targetRings(b, target, to, t, partialTick);
                }
            }
        }
    }

    private static void targetRings(FxBatch b, Target target, Vec3 chest, float t, float partialTick) {
        FxShapes.ring(b, chest.add(0, -0.1, 0), 0.62F, 1.5F * FxMath.PX, FxShapes.GOLD, 1F, null, FxShapes.WHITE, 3);
        Entity e = target.entityId() >= 0 ? level(target.entityId()) : null;
        Vec3 feet = e != null ? FxShapes.feet(e, partialTick) : chest.add(0, -1, 0);
        float pulse = 0.5F + 0.5F * (float) Math.cos(t * 2 * Math.PI / 10);
        FxShapes.ring(b, feet.add(0, 0.02, 0), 0.55F + 0.12F * pulse, 1.5F * FxMath.PX, FxShapes.GOLD, 0.8F, null, 0,
                0);
    }

    private static void renderBroken(FxBatch b, LinkSet set, float k) {
        float alpha = FxMath.brokenAlpha(k);
        if (alpha <= 0) {
            return;
        }
        int colour = FxBatch.mix(FxShapes.GOLD, FxShapes.GREY, FxMath.brokenGrey(k));
        double drop = FxMath.brokenDrop(k);
        for (Vec3[] pts : set.frozen) {
            for (int i = 0; i < pts.length && b.room(); i++) {
                if (!FxMath.brokenSquareShown(i, k)) {
                    continue;
                }
                int piece = i / FxMath.PIECE;
                double side = (FxMath.hash(piece, 7, 0) - 0.5) * 0.08 * k;
                double fore = (FxMath.hash(piece, 9, 0) - 0.5) * 0.06 * k;
                Vec3 p = pts[i];
                b.square(p.x + side, p.y - drop, p.z + fore, 2 * FxMath.PX, colour, alpha);
            }
        }
    }
}
