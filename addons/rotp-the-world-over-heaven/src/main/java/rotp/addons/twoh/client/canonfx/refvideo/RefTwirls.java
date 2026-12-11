package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * The erases and light warps in progress on this client (ADDENDUM-55 sections 9 to 11.2): every client that receives the
 * overwrite's release plays them. The overwrite's effects (front lane, EraseFx / OwFx) start them; this class keeps them
 * on the canon FX clock, hands the twirl pass its regions and draws the erase's classic decoration. An erase stays where
 * the body stood; a light warp follows its target while this client still has it. At most {@link #CAP}.
 */
public final class RefTwirls {
    public static final int CAP = 16;
    public static final double RANGE = 96.0;

    /** One twirl: its target, where it stood and its size, its start (FxClock ticks), an erase or a light warp. */
    public record Twirl(int entityId, Vec3 feet, double h, double w, long start, boolean erase) {
        public double ticks() {
            return erase ? EraseTwirl.ERASE_TICKS : EraseTwirl.LIGHT_TICKS;
        }
    }

    /** What the pass draws for one twirl this frame: the region's centre, half axes, strength and its twist. */
    public record Region(Vec3 centre, double rx, double ry, double strength, double max, int power, double pinch) {}

    private static final List<Twirl> TWIRLS = new ArrayList<>();
    private static final RefTwirlFrame FRAME = new RefTwirlFrame();

    private RefTwirls() {}

    @OnlyIn(Dist.CLIENT)
    private static long now() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0L : FxClock.ticks(level);
    }

    /** An erased body (its feet and size where it stood): the twirl, its collapse and decoration. */
    @OnlyIn(Dist.CLIENT)
    public static void erase(int entityId, Vec3 feet, double h, double w) {
        erase(entityId, feet, h, w, now());
    }

    static void erase(int entityId, Vec3 feet, double h, double w, long start) {
        add(new Twirl(entityId, feet, h, w, start, true));
    }

    /** Any other overwrite released on a target: the light warp. */
    @OnlyIn(Dist.CLIENT)
    public static void light(int entityId, Vec3 feet, double h, double w) {
        add(new Twirl(entityId, feet, h, w, now(), false));
    }

    static void add(Twirl t) {
        TWIRLS.removeIf(o -> o.entityId() == t.entityId() && o.erase() == t.erase() && t.entityId() >= 0);
        if (TWIRLS.size() >= CAP) {
            TWIRLS.remove(0);
        }
        TWIRLS.add(t);
    }

    @OnlyIn(Dist.CLIENT)
    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        TWIRLS.removeIf(t -> now - t.start() > t.ticks() + 1 || now < t.start());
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

    /** An erase's decoration is showing (the realistic item's active flag). */
    public static boolean anyErase() {
        for (Twirl t : TWIRLS) {
            if (t.erase()) {
                return true;
            }
        }
        return false;
    }

    /** Where a twirl is this frame: an erase where it stood, a light warp on its target while this client has it. */
    @OnlyIn(Dist.CLIENT)
    public static Vec3 feet(ClientLevel level, Twirl t, float partial) {
        if (!t.erase() && t.entityId() >= 0) {
            Entity e = level.getEntity(t.entityId());
            if (e != null) {
                return e.getPosition(partial);
            }
        }
        return t.feet();
    }

    /** The regions to twist now ({@code now}: FxClock ticks with the partial tick), within RANGE of the camera. */
    @OnlyIn(Dist.CLIENT)
    public static List<Region> regions(ClientLevel level, Vec3 camera, float now, float partial) {
        return regions(camera, now, t -> feet(level, t, partial));
    }

    static List<Region> regions(Vec3 camera, float now, Function<Twirl, Vec3> feet) {
        List<Region> out = new ArrayList<>();
        for (Twirl t : TWIRLS) {
            Region r = region(t, feet.apply(t), now - t.start());
            if (r != null && r.centre().distanceToSqr(camera) <= RANGE * RANGE) {
                out.add(r);
            }
        }
        return out;
    }

    /** One twirl's region at age {@code age} ticks, or null while it does not move anything. */
    public static Region region(Twirl t, Vec3 feet, double age) {
        double s = t.erase() ? EraseTwirl.warpStrength(age) : EraseTwirl.lightStrength(age);
        if (s <= 0.0) {
            return null;
        }
        double[] rad = EraseTwirl.radii(t.h(), t.w(), t.erase() ? EraseTwirl.PAD : EraseTwirl.LIGHT_PAD);
        return new Region(feet.add(0.0, EraseTwirl.CENTRE * t.h(), 0.0), rad[0], rad[1], s,
                t.erase() ? EraseTwirl.MAX : EraseTwirl.LIGHT_MAX, t.erase() ? EraseTwirl.POWER : EraseTwirl.LIGHT_POWER,
                EraseTwirl.PINCH);
    }

    /** AFTER_PARTICLES: the erases' classic decoration (the purple arcs, the pale violet glow). */
    @OnlyIn(Dist.CLIENT)
    public static void render(FxDraw.Ctx ctx, float now) {
        if (TWIRLS.isEmpty()) {
            return;
        }
        Vector3f r = TexelPlane.right(ctx);
        Vector3f u = new Vector3f(ctx.up());
        Vector3f f = new Vector3f(ctx.left()).cross(ctx.up()).normalize();
        for (Twirl t : TWIRLS) {
            if (!t.erase()) {
                continue;
            }
            for (EraseTwirl.Draw d : EraseTwirl.draws(t.feet(), t.h(), t.w(), seed(t), now - t.start(), r, u, f)) {
                TexelPlane.draw(ctx.opaque(), ctx, d.at(), d.texels());
            }
        }
    }

    /** The decoration's seed: the target's id (every client draws the same arcs and motes). */
    public static long seed(Twirl t) {
        return t.entityId();
    }
}
