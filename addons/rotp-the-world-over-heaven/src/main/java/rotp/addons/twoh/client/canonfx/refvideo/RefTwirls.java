package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntLists;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.overwrite.fx.WritePlace;

/**
 * The erases and light warps in progress on this client: every client that receives the overwrite's release or the
 * annihilation plays them. The overwrite's effects (EraseFx's scene, OwFx) start them; this class keeps them on the canon
 * FX clock, hands the twirl pass its regions and draws the classic motes. Bodies erased within
 * {@link EraseTwirl#MERGE_TICKS} and {@link EraseTwirl#MERGE_BLOCKS} of each other share one erase group: one start, one
 * seed, one region over the union of their boxes. A light warp follows its target while this client still has it and
 * never joins a group. The pass marks every twirl it could draw; a light warp it missed shows a small swirl instead, an
 * erase group's bodies twist themselves. At most {@link #CAP}.
 */
public final class RefTwirls {
    public static final int CAP = 16;
    public static final double RANGE = 96.0;

    /** One twirl: a light warp on one target, or an erase group. Times are FxClock ticks. */
    public static final class Twirl {
        private final boolean erase;
        private final int entityId;
        private final long start;
        private final long addedFrame;
        private final Vec3 feet;
        private final double h;
        private final double w;
        private final IntArrayList members = new IntArrayList();
        private AABB box;
        @Nullable private AABB grownFrom;
        private double grownAt;
        private long coveredFrame = Long.MIN_VALUE;
        private boolean fallback;

        private Twirl(boolean erase, int entityId, Vec3 feet, double h, double w, AABB box, long start) {
            this.erase = erase;
            this.entityId = entityId;
            this.feet = feet;
            this.h = h;
            this.w = w;
            this.box = box;
            this.start = start;
            this.addedFrame = frame;
            if (erase) {
                members.add(entityId);
            }
        }

        public boolean erase() {
            return erase;
        }

        /** A light warp's target; an erase group's first body (its seed). */
        public int entityId() {
            return entityId;
        }

        public long start() {
            return start;
        }

        /** A light warp's target's feet when it began; an erase group's union's bottom centre. */
        public Vec3 feet() {
            return erase ? new Vec3((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2) : feet;
        }

        public double ticks() {
            return erase ? EraseTwirl.ERASE_TICKS : EraseTwirl.LIGHT_TICKS;
        }

        /** The bodies of an erase group (none for a light warp). */
        public IntList members() {
            return IntLists.unmodifiable(members);
        }

        /** An erase group's union at {@code now}, easing to its new size after a body joined. */
        public AABB box(double now) {
            if (grownFrom == null || now >= grownAt + EraseTwirl.GROW_TICKS) {
                return box;
            }
            double k = EraseTwirl.smooth01((now - grownAt) / EraseTwirl.GROW_TICKS);
            AABB a = grownFrom;
            return new AABB(a.minX + (box.minX - a.minX) * k, a.minY + (box.minY - a.minY) * k,
                    a.minZ + (box.minZ - a.minZ) * k, a.maxX + (box.maxX - a.maxX) * k,
                    a.maxY + (box.maxY - a.maxY) * k, a.maxZ + (box.maxZ - a.maxZ) * k);
        }

        private void join(int id, AABB more, long at) {
            members.add(id);
            AABB union = box.minmax(more);
            if (!union.equals(box)) {
                grownFrom = box(at);
                grownAt = at;
                box = union;
            }
        }
    }

    /** What the pass draws for one twirl this frame: the region's centre, half axes, strength and its twist. */
    public record Region(Vec3 centre, double rx, double ry, double strength, double max, int power, double pinch) {}

    private static final List<Twirl> TWIRLS = new ArrayList<>();
    private static final RefTwirlFrame FRAME = new RefTwirlFrame();
    /** Frames begun (RefTwirlPass.beginFrame), for the pass's marks. */
    private static long frame;

    private RefTwirls() {}

    @OnlyIn(Dist.CLIENT)
    private static long now() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0L : FxClock.ticks(level);
    }

    /**
     * An erased body's box in the world at {@code start}: it joins the erase group begun at most MERGE_TICKS before
     * whose union's centre lies within MERGE_BLOCKS of the box's, or begins a group. A body already in a group stays in
     * it. Returns the body's group.
     */
    public static Twirl erase(int entityId, AABB box, long start) {
        for (Twirl t : TWIRLS) {
            if (t.erase && entityId >= 0 && t.members.contains(entityId)) {
                return t;
            }
        }
        Vec3 at = box.getCenter();
        for (Twirl t : TWIRLS) {
            long late = start - t.start;
            if (t.erase && late >= 0 && late <= EraseTwirl.MERGE_TICKS
                    && t.box.getCenter().distanceTo(at) <= EraseTwirl.MERGE_BLOCKS) {
                t.join(entityId, box, start);
                return t;
            }
        }
        Twirl t = new Twirl(true, entityId, Vec3.ZERO, 0.0, 0.0, box, start);
        add(t);
        return t;
    }

    /** A standing body's box: feet, height and width. */
    public static AABB box(Vec3 feet, double h, double w) {
        return new AABB(feet.x - w / 2, feet.y, feet.z - w / 2, feet.x + w / 2, feet.y + h, feet.z + w / 2);
    }

    static Twirl erase(int entityId, Vec3 feet, double h, double w, long start) {
        return erase(entityId, box(feet, h, w), start);
    }

    /** Any other overwrite released on a target: the light warp. */
    @OnlyIn(Dist.CLIENT)
    public static void light(int entityId, Vec3 feet, double h, double w) {
        light(entityId, feet, h, w, now());
    }

    static Twirl light(int entityId, Vec3 feet, double h, double w, long start) {
        Twirl t = new Twirl(false, entityId, feet, h, w, box(feet, h, w), start);
        add(t);
        return t;
    }

    private static void add(Twirl t) {
        if (!t.erase) {
            TWIRLS.removeIf(o -> !o.erase && o.entityId == t.entityId && t.entityId >= 0);
        }
        if (TWIRLS.size() >= CAP) {
            TWIRLS.remove(0);
        }
        TWIRLS.add(t);
    }

    @OnlyIn(Dist.CLIENT)
    public static void tick(ClientLevel level) {
        tick(FxClock.ticks(level));
    }

    static void tick(long now) {
        TWIRLS.removeIf(t -> now - t.start > t.ticks() + 1 || now < t.start);
    }

    public static void clear() {
        TWIRLS.clear();
        FRAME.clearDepth();
    }

    static RefTwirlFrame frame() {
        return FRAME;
    }

    public static List<Twirl> twirls() {
        return Collections.unmodifiableList(TWIRLS);
    }

    /** An erase's motes may be showing (the realistic item's active flag). */
    public static boolean anyErase() {
        for (Twirl t : TWIRLS) {
            if (t.erase) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------- the pass's marks

    /** A frame begins (RefTwirlPass.beginFrame): a light warp the pass missed last frame keeps its swirl to its end. */
    public static void nextFrame() {
        frame++;
        for (Twirl t : TWIRLS) {
            if (!t.erase && !t.fallback && EraseTwirl.passMissed(t.addedFrame, t.coveredFrame, frame)) {
                t.fallback = true;
            }
        }
    }

    /** The pass drew this frame's regions, or had none of them to draw (off range, not moving yet). */
    public static void covered() {
        for (Twirl t : TWIRLS) {
            t.coveredFrame = frame;
        }
    }

    /** An erase group the pass missed last frame: its bodies twist themselves (EraseFx). */
    public static boolean meshTwist(Twirl t) {
        return t.erase && EraseTwirl.passMissed(t.addedFrame, t.coveredFrame, frame);
    }

    /** A light warp shows its fallback swirl now ({@code now}: FxClock ticks with the partial tick). */
    public static boolean fallback(Twirl t, double now) {
        return !t.erase && t.fallback && EraseTwirl.lightStrength(now - t.start) > 0.0;
    }

    /** A light warp the pass missed is still running (the realistic item's active flag). */
    public static boolean anyLightFallback() {
        for (Twirl t : TWIRLS) {
            if (!t.erase && t.fallback) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------- regions

    /** Where a light warp is this frame: on its target while this client has it, else where it began. */
    @OnlyIn(Dist.CLIENT)
    public static Vec3 feet(ClientLevel level, Twirl t, float partial) {
        if (!t.erase && t.entityId >= 0) {
            Entity e = level.getEntity(t.entityId);
            if (e != null) {
                return WritePlace.of(e, partial).feet();
            }
        }
        return t.feet();
    }

    /**
     * The regions to twist now ({@code now}: FxClock ticks with the partial tick), within RANGE of the camera. In first
     * person the camera's own body's erase is left out, so the victim's view never sits inside its own vortex.
     */
    @OnlyIn(Dist.CLIENT)
    public static List<Region> regions(ClientLevel level, Camera camera, float now, float partial) {
        Entity viewer = camera.getEntity();
        int local = !camera.isDetached() && viewer != null ? viewer.getId() : -1;
        return regions(camera.getPosition(), now, t -> feet(level, t, partial), local);
    }

    static List<Region> regions(Vec3 camera, float now, Function<Twirl, Vec3> feet) {
        return regions(camera, now, feet, -1);
    }

    /** {@code localViewer}: the first-person camera's entity id, or -1. */
    public static List<Region> regions(Vec3 camera, double now, Function<Twirl, Vec3> feet, int localViewer) {
        List<Region> out = new ArrayList<>();
        for (Twirl t : TWIRLS) {
            // A light warp the pass once missed keeps its swirl to its end instead (nextFrame); never both.
            if (t.erase ? localViewer >= 0 && t.members.contains(localViewer) : t.fallback) {
                continue;
            }
            Region r = region(t, feet.apply(t), now);
            if (r != null && r.centre().distanceToSqr(camera) <= RANGE * RANGE) {
                out.add(r);
            }
        }
        return out;
    }

    /** One twirl's region at {@code now}, or null while it does not move anything (a light warp where it began). */
    @Nullable
    public static Region region(Twirl t, double now) {
        return region(t, t.feet(), now);
    }

    @Nullable
    private static Region region(Twirl t, Vec3 lightFeet, double now) {
        double age = now - t.start;
        if (t.erase) {
            double s = EraseTwirl.warpStrength(age);
            if (s <= 0.0) {
                return null;
            }
            AABB b = t.box(now);
            return new Region(centre(b), Math.max(b.getXsize(), b.getZsize()) / 2 + EraseTwirl.PAD,
                    b.getYsize() / 2 + EraseTwirl.PAD, s, EraseTwirl.MAX, EraseTwirl.POWER, EraseTwirl.PINCH);
        }
        double s = EraseTwirl.lightStrength(age);
        if (s <= 0.0) {
            return null;
        }
        double[] rad = EraseTwirl.radii(t.h, t.w, EraseTwirl.LIGHT_PAD);
        return new Region(lightFeet.add(0.0, EraseTwirl.CENTRE * t.h, 0.0), rad[0], rad[1], s, EraseTwirl.LIGHT_MAX,
                EraseTwirl.LIGHT_POWER, EraseTwirl.PINCH);
    }

    /** The point an erase group's bodies shrink to at {@code now}: its union's centre, at 0.55 of its height. */
    public static Vec3 centre(Twirl t, double now) {
        return t.erase ? centre(t.box(now)) : t.feet.add(0.0, EraseTwirl.CENTRE * t.h, 0.0);
    }

    private static Vec3 centre(AABB b) {
        return new Vec3((b.minX + b.maxX) / 2, b.minY + EraseTwirl.CENTRE * (b.maxY - b.minY), (b.minZ + b.maxZ) / 2);
    }

    // ---------------------------------------------------------------------------------------------- classic picture

    /** AFTER_PARTICLES: the erases' motes, and the swirl of a light warp the pass missed. */
    @OnlyIn(Dist.CLIENT)
    public static void render(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {
        if (TWIRLS.isEmpty()) {
            return;
        }
        Vector3f r = TexelPlane.right(ctx);
        Vector3f u = new Vector3f(ctx.up());
        for (Twirl t : TWIRLS) {
            if (t.erase) {
                for (EraseTwirl.Draw d : EraseTwirl.draws(t.feet(), seed(t), now - t.start)) {
                    TexelPlane.draw(ctx.opaque(), ctx, d.at(), d.texels());
                }
            } else if (fallback(t, now)) {
                Vec3 c = feet(level, t, partial).add(0.0, EraseTwirl.CENTRE * t.h, 0.0);
                double[] rad = EraseTwirl.radii(t.h, t.w, EraseTwirl.LIGHT_PAD);
                double[][] motes = EraseTwirl.lightSwirl(seed(t), now - t.start, rad[0], rad[1]);
                for (int m = 0; m < motes.length; m++) {
                    double x = motes[m][0];
                    double y = motes[m][1];
                    Vec3 at = c.add(r.x() * x + u.x() * y, r.y() * x + u.y() * y, r.z() * x + u.z() * y);
                    TexelPlane.draw(ctx.opaque(), ctx, at, EraseTwirl.swirlTexels(m * 5, motes[m][2]));
                }
            }
        }
    }

    /** The motes' seed: the target's id, or where a block target stood (every client draws the same motes). */
    public static long seed(Twirl t) {
        if (t.entityId >= 0) {
            return t.entityId;
        }
        Vec3 f = t.feet();
        return RefSeeds.mix((long) Math.floor(f.x), (long) Math.floor(f.y), (long) Math.floor(f.z));
    }
}
