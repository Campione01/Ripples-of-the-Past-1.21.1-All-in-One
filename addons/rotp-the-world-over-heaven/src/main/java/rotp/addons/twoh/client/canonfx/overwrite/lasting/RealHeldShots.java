package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import java.util.Comparator;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefAura;

/**
 * Projectiles held in the air and let go: each hangs in a small dark haze with a tongue of the aura at its tail; let go, the
 * tongue is torn out along its flight and the haze stays behind for a moment. Which, and for how long, is
 * HeldProjectileFx's.
 */
@OnlyIn(Dist.CLIENT)
public final class RealHeldShots extends LastingItem {
    public static final RealHeldShots INSTANCE = new RealHeldShots();
    /** Of more of them than this the farther ones have the light at the tail alone. */
    private static final int WHOLE_SHOTS = 16;
    private static final float HELD_WIDE = 0.12F;
    private static final float FLYING_WIDE = 0.075F;
    private static final float HAZE = 0.40F;
    private static final float LONGEST_TRAIL = 2.4F;
    private static final float COMES_TICKS = 4.0F;

    private final Tongues tongues = new Tongues();
    private Source source = partial -> List.of();

    /**
     * One of them in one frame.
     *
     * @param at      its middle, or where it was held if it has left its haze there
     * @param heading the unit direction it points or flies in, null if it has none
     * @param tail    how far its tail is from its middle, in blocks
     * @param much    0 to 1
     * @param age     ticks since it was held, with the partial tick
     * @param number  its own
     * @param trail   from its oldest kept place to the newest while it flies; empty while it is held
     * @param left    it has gone: only the haze is left here
     * @param shaft   the middle of what is seen of it, in the world: an arrow is drawn farther back than forward
     * @param loose   its trail has ended, and it is no longer there
     */
    public record Shot(Vec3 at, @Nullable Vec3 heading, float tail, float much, float age, int number, List<Vec3> trail,
            boolean left, Vec3 shaft, boolean loose) {}

    /** HeldProjectileFx: what is to be seen now. */
    public interface Source {
        List<Shot> shots(float partial);
    }

    private RealHeldShots() {
        super(RealFx.Item.HELD_SHOTS);
    }

    public void from(Source source) {
        this.source = source;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return !source.shots(0.0F).isEmpty();
    }

    @Override
    public void collect(RealFxFrame frame) {
        List<Shot> shots = nearestFirst(frame.camera(), frame.partial());
        tongues.begin(frame.now());
        for (int rank = 0; rank < shots.size(); rank++) {
            Shot shot = shots.get(rank);
            if (rank < WHOLE_SHOTS) {
                // its own time: in a stopped one it stands
                tongues.runBy(shot.age());
                whole(tongues, shot, frame.camera());
            } else if (!shot.left()) {
                frame.glow(tail(shot), 0.05F, RealRefAura.LITE_GLOW, 0.8F * shot.much());
            }
        }
        tongues.draw(frame.batch());
    }

    /** What is to be seen in this frame, for either style. */
    public List<Shot> nearestFirst(Vec3 camera, float partial) {
        List<Shot> shots = source.shots(partial);
        shots.sort(Comparator.comparingDouble(shot -> shot.at().distanceToSqr(camera)));
        return shots;
    }

    /** Where its light sits. */
    public static Vec3 tail(Shot shot) {
        return shot.heading() == null ? shot.at() : shot.at().subtract(shot.heading().scale(shot.tail()));
    }

    /** One of the nearest, with its tongue and its haze; {@code camera} in the world. */
    public static void whole(TongueSink tongues, Shot shot, Vec3 camera) {
        // the noise wants small numbers
        float number = 0.37F * Math.floorMod(shot.number(), 211);
        Vector3f middle = relative(camera, shot.at());
        if (shot.left()) {
            Vector3f above = new Vector3f(middle).add(0.0F, 0.01F, 0.0F);
            tongues.add(middle, middle, above, 0.001F, shot.much(), number, middle, 1.1F * HAZE);
            return;
        }
        float sway = (float) Math.sin(0.35 * shot.age() + 2.1 * number);
        Vector3f root = relative(camera, tail(shot));
        if (!shot.trail().isEmpty()) {
            Vector3f tip = relative(camera, shot.trail().getFirst());
            Vector3f mid = relative(camera, shot.trail().get(shot.trail().size() / 2));
            float far = tip.distance(root);
            if (far > LONGEST_TRAIL) {
                mid = new Vector3f(root).lerp(mid, LONGEST_TRAIL / far);
                tip = new Vector3f(root).lerp(tip, LONGEST_TRAIL / far);
            }
            tongues.add(root, mid.add(0.0F, 0.03F * sway, 0.0F), tip, FLYING_WIDE, shot.much(), number);
            return;
        }
        float in = smooth(shot.age() / COMES_TICKS);
        float far = (0.52F + 0.08F * sway) * in;
        Vector3f back = shot.heading() == null ? new Vector3f(0.0F, 0.6F, 0.0F) : shot.heading().toVector3f().negate();
        Vector3f mid = new Vector3f(root).fma(0.5F * far, back).add(0.0F, 0.03F + 0.03F * sway, 0.0F);
        Vector3f tip = new Vector3f(root).fma(far, back).add(0.0F, 0.16F * in, 0.0F);
        tongues.add(root, mid, tip, HELD_WIDE, in * shot.much(), number, middle, HAZE);
    }

    private static Vector3f relative(Vec3 camera, Vec3 at) {
        return at.subtract(camera).toVector3f();
    }

    @Override
    public void close() {
        tongues.close();
    }
}
