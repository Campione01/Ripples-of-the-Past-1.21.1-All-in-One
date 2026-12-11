package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.joml.Vector3f;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * A first mark (ADDENDUM-55 section 9): the server broadcasts it to everyone tracking the target, with the touched point;
 * a touch on a target that already has a mark only refreshes it and sends nothing. Every client that gets the event
 * draws the cracks (MarkCracks) on a plane turned to its own camera, FRONT blocks in front of the point. The overhead
 * mark is the caster's own and is not this. At most {@link #CAP} at once, the newest kept.
 */
@OnlyIn(Dist.CLIENT)
public final class MarkCrackFx {
    public static final int CAP = 16;

    /** One first mark: the target, the touched point, the seed of its cracks, its start (FxClock ticks). */
    public record Mark(int targetId, Vec3 touch, long seed, long start, List<MarkCracks.Crack> cracks) {}

    private static final List<Mark> MARKS = new ArrayList<>();

    private MarkCrackFx() {}

    /**
     * The entry for the server's first-mark event (target entity id, touched point). The backend's payload is not out
     * yet: its client hook calls this as soon as it lands; the fixture calls it today.
     */
    public static void firstMark(ClientLevel level, int targetId, double x, double y, double z) {
        long seed = seed(targetId, x, y, z);
        MARKS.removeIf(m -> m.targetId() == targetId);
        if (MARKS.size() >= CAP) {
            MARKS.remove(0);
        }
        MARKS.add(new Mark(targetId, new Vec3(x, y, z), seed, FxClock.ticks(level), MarkCracks.clusters(seed)));
    }

    /** The same event gives the same cracks on every client. */
    public static long seed(int targetId, double x, double y, double z) {
        return RefSeeds.mix(targetId, (long) Math.floor(x * 16.0), (long) Math.floor(y * 16.0),
                (long) Math.floor(z * 16.0));
    }

    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        MARKS.removeIf(m -> now - m.start() > MarkCracks.TICKS + 1 || now < m.start() - 40);
    }

    /** The cracks' plane for a viewer looking along {@code forward}: the touched point moved toward the viewer. */
    public static Vec3 origin(Vec3 touch, Vector3f forward) {
        return touch.subtract(forward.x() * MarkCracks.FRONT, forward.y() * MarkCracks.FRONT,
                forward.z() * MarkCracks.FRONT);
    }

    /** The camera's forward from the context's left and up vectors. */
    public static Vector3f forward(FxDraw.Ctx ctx) {
        return new Vector3f(ctx.left()).cross(ctx.up()).normalize();
    }

    /** AFTER_PARTICLES, the classic picture: opaque texels and the added spark. */
    public static void render(FxDraw.Ctx ctx, ClientLevel level, float now) {
        if (MARKS.isEmpty()) {
            return;
        }
        Vector3f forward = forward(ctx);
        for (Mark m : MARKS) {
            float t = now - m.start();
            if (t < 0 || t >= MarkCracks.TICKS) {
                continue;
            }
            Vec3 o = origin(m.touch(), forward);
            TexelPlane.draw(ctx.opaque(), ctx, o, MarkCracks.texels(m.cracks(), t, 1.0, true));
            if (t < 2) {
                Vec3 s = o.subtract(forward.x() * 0.01, forward.y() * 0.01, forward.z() * 0.01);
                TexelPlane.draw(ctx.additive(), ctx, s, MarkCracks.spark(t));
            }
        }
    }

    public static List<Mark> marks() {
        return Collections.unmodifiableList(MARKS);
    }

    public static int active() {
        return MARKS.size();
    }

    public static void clear() {
        MARKS.clear();
    }
}
