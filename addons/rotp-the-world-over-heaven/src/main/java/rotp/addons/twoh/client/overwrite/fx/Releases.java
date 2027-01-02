package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.HeldClock;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlare;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealBlockChange;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The writes whose picture is running, and what is to be drawn of them in a frame ({@link #written}), whichever way it is
 * drawn: a block that is written on and a thing that is taken away have a front that runs over them, everything else has the
 * one flare, on the body it is written on; where somebody was moved, one at the place left and one where they arrived. Not
 * here: a world rule and a place, which have only the light warp of every overwrite, an item ({@link BodyWriteFx}), the erase
 * of a living target and the revive.
 */
final class Releases {
    private static final float FLARE_TICKS = AuraFlare.TICKS;
    private static final float FRONT_TICKS = RealBlockChange.TICKS;
    /** The width of a flare at a place where nobody is, in blocks. */
    private static final float PLACE_WIDTH = 0.6F;

    static final class Release {
        final FxStyle style;
        final int entityId;
        final long start;
        final int seed;
        /** Where it stood at the release, for one that is moved the place it left, and the body's size then. */
        final Vec3 feet;
        final float height;
        final float width;
        /** A written block, what stood there then, and the viewer's eye ({@link Written}). */
        @Nullable final BlockPos block;
        @Nullable final BlockState was;
        final Vec3 seenFrom;
        final BodyBond bond;
        /** It stands while a stopped time holds what is written on. */
        private final HeldClock clock = new HeldClock(true);
        @Nullable Vec3 arrived;
        /** By its own time, as {@link #own} has it. */
        double arrivedAt;
        Vec3 last;

        /** @param ownPath the operation's path when it is one of ours (rotp_twoh), else null */
        Release(FxStyle style, @Nullable String ownPath, int entityId, long start, Vec3 feet, float height, float width,
                @Nullable BlockPos block, @Nullable BlockState was, Vec3 seenFrom) {
            this.style = style;
            this.entityId = entityId;
            this.start = start;
            this.feet = feet;
            this.height = height;
            this.width = width;
            this.last = feet;
            this.block = block;
            this.was = was;
            this.seenFrom = seenFrom;
            this.seed = entityId * 31 + (int) start;
            this.bond = new BodyBond(entityId >= 0 && style.goesWithItsBody(ownPath));
        }

        /** The level's time less what it has stood still. */
        private double own(double now) {
            return now - clock.stood(now, held());
        }

        private boolean held() {
            Entity e = entity(entityId);
            var level = Minecraft.getInstance().level;
            return e != null ? StoppedTime.holds(e) : level != null && StoppedTime.holds(level, block != null ? block : BlockPos.containing(feet));
        }

        private float share(double own) {
            long tick = (long) Math.floor(own);
            return bond.share(tick, (float) (own - tick));
        }
    }

    private final List<Release> active = new ArrayList<>();

    void add(Release r) {
        if (r.block == null && !r.style.flares() && r.style != FxStyle.ERASE_OBJECT) {
            return;
        }
        // a new release on the same target replaces a still-running one of the same kind
        active.removeIf(o -> o.entityId >= 0 && o.entityId == r.entityId && o.style == r.style);
        active.add(r);
        // whether time is stopped there already counts from here on
        r.own(r.start);
    }

    void clear() {
        active.clear();
    }

    /** This body has left the client's level: whatever flares on it is over. */
    void bodyLeft(int entityId) {
        for (Release r : active) {
            if (r.entityId == entityId) {
                r.bond.left();
            }
        }
    }

    @Nullable
    private static Entity entity(int id) {
        Minecraft mc = Minecraft.getInstance();
        return id >= 0 && mc.level != null ? mc.level.getEntity(id) : null;
    }

    void tick(long now) {
        for (Iterator<Release> it = active.iterator(); it.hasNext();) {
            Release r = it.next();
            double own = r.own(now);
            double age = own - r.start;
            if (age > FLARE_TICKS + (r.arrived != null ? Math.max(0, r.arrivedAt - r.start) : 0) + 2 || age < -40) {
                it.remove();
                continue;
            }
            Entity e = entity(r.entityId);
            if (e instanceof LivingEntity living && living.isDeadOrDying()) {
                r.bond.died((long) Math.floor(own));
            }
            if (r.style == FxStyle.POSITION && r.arrived == null && age <= 12 && e != null) {
                Vec3 p = WritePlace.of(e, 1F).feet();
                if (p.distanceTo(r.last) > 1.5) {
                    r.arrived = p;
                    r.arrivedAt = own;
                }
                r.last = p;
            }
        }
    }

    /** The one who sees this release has their own eyes in its body. */
    private static boolean onViewer(Release r) {
        Entity e = entity(r.entityId);
        return e != null && FxShapes.viewerInside(e);
    }

    private static boolean flares(Release r) {
        return r.block == null && r.style.flares();
    }

    boolean anyWritten() {
        return !active.isEmpty();
    }

    /** What is to be drawn of them now, in the order they came; on one body only the youngest. */
    List<Written> written(long now, float partialTick) {
        List<Written> out = new ArrayList<>();
        for (int i = 0; i < active.size(); i++) {
            Release r = active.get(i);
            double own = r.own(now + (double) partialTick);
            float age = (float) (own - r.start);
            if (!flares(r)) {
                if (age >= 0 && age < FRONT_TICKS) {
                    out.add(new Written(false, r.entityId, r.feet, r.width, r.height, age, 1F, ownSeed(r), r.seenFrom, false,
                            r.block, r.was));
                }
                continue;
            }
            if (r.arrived != null && age >= 0 && age < FLARE_TICKS) {
                out.add(new Written(true, -1, r.feet, r.width, r.height, age, 1F, ownSeed(r), r.seenFrom, false, null, null));
            }
            float here = r.arrived == null ? age : (float) (own - r.arrivedAt);
            float share = r.share(own);
            if (share > 0F && here >= 0 && here < FLARE_TICKS && !outdone(i)) {
                out.add(here(r, here, share, partialTick));
            }
        }
        return out;
    }

    /** The flare where the target is now; where it was sent away from, or arrived and is gone since, there is only the place. */
    private static Written here(Release r, float age, float share, float partialTick) {
        Entity e = entity(r.entityId);
        if (e == null && r.entityId >= 0 && r.style == FxStyle.POSITION) {
            // not the seed of the flare at the place it left
            return new Written(true, -1, r.arrived != null ? r.arrived : r.feet, r.width, r.height, age, share, ownSeed(r) + 1,
                    r.seenFrom, false, null, null);
        }
        WritePlace place = e != null ? WritePlace.of(e, FxShapes.drawnTick(e, partialTick))
                : new WritePlace(r.feet, r.entityId < 0 ? PLACE_WIDTH : r.width, r.height);
        return new Written(true, r.entityId, place.feet(), place.width(), place.height(), age,
                share, ownSeed(r), r.seenFrom, onViewer(r), null, null);
    }

    /** Blocks and places written in one tick would all have the same seed. */
    private static int ownSeed(Release r) {
        return r.entityId >= 0 ? r.seed : r.seed * 31 + (r.block != null ? r.block.hashCode() : r.feet.hashCode());
    }

    /** A younger write on the same body has the flare now. */
    private boolean outdone(int index) {
        int entityId = active.get(index).entityId;
        for (int i = index + 1; i < active.size(); i++) {
            if (entityId >= 0 && active.get(i).entityId == entityId && flares(active.get(i))) {
                return true;
            }
        }
        return false;
    }

    /** Whether a flare is on this body now, or was begun on it and is not over yet. */
    boolean flaresOn(int entityId, long now) {
        for (Release r : active) {
            if (r.entityId == entityId && flares(r) && r.own(now) - (r.arrived != null ? r.arrivedAt : r.start) < FLARE_TICKS
                    && r.share(r.own(now)) > 0F) {
                return true;
            }
        }
        return false;
    }
}
