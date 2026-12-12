package rotp.addons.tusk.client.render.nail;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import rotp.addons.tusk.entity.SurfacePath;

/**
 * Which way the hole body faces in one frame. The look synced on the body reaches a client a server round trip late
 * and changes once a tick, so a body drawn straight from it trailed behind a turning camera and caught up in steps.
 * The pilot's own body takes the look its camera was built from this frame; another player's body eases from its
 * previous synced tick to the latest, as vanilla eases a mob's turn.
 */
public final class HoleBodyPose {
    private static final int FORGET_TICKS = 40;

    private final Int2ObjectMap<Track> tracks = new Int2ObjectOpenHashMap<>();
    private long swept = Long.MIN_VALUE;

    public record Pose(Quaternionf frame, float pitch) {}

    /** The pilot's own body: the client's look of this frame on the hole's surface. */
    public static Pose pilot(Direction normal, Vec3 look, Vec3 forward, Quaternionf synced) {
        Quaternionf frame = frame(normal, forward);
        return new Pose(frame != null ? frame : new Quaternionf(synced), pitch(look, normal));
    }

    /**
     * Columns left, normal and forward (the flipped player model faces +z), with forward laid onto the surface; null
     * when forward has nothing along it.
     */
    @Nullable
    public static Quaternionf frame(Direction normal, Vec3 forward) {
        Vec3 up = SurfacePath.normal(normal);
        Vec3 ahead = forward.subtract(up.scale(forward.dot(up)));
        if (!(ahead.lengthSqr() > 1.0E-6)) {
            return null;
        }
        ahead = ahead.normalize();
        Vec3 left = up.cross(ahead);
        return new Quaternionf().setFromNormalized(new Matrix3f()
                .setColumn(0, left.toVector3f())
                .setColumn(1, up.toVector3f())
                .setColumn(2, ahead.toVector3f()));
    }

    /** The look's tilt off the surface: the angle the head and the reaching arms take. */
    public static float pitch(Vec3 look, Direction normal) {
        return (float) -Math.asin(Mth.clamp(look.dot(SurfacePath.normal(normal)), -1.0, 1.0));
    }

    /** The 1.21.1 camera looks down its -z; the body frame looks down +z, as the 1.20.1 camera the donor read did. */
    public static Quaternionf cameraFrame(Quaternionf camera) {
        return new Quaternionf(camera).rotateY((float) Math.PI);
    }

    /** Another player's body, eased from its previous synced tick to the latest; a new body or a gap starts still. */
    public Pose eased(int id, int tick, long time, Quaternionf frame, float pitch, float partial) {
        if (time != swept) {
            swept = time;
            tracks.values().removeIf(track -> track.seen > time || time - track.seen > FORGET_TICKS);
        }
        Track track = tracks.get(id);
        if (track == null) {
            track = new Track();
            tracks.put(id, track);
        }
        if (!track.started || track.tick != tick) {
            boolean next = track.started && tick == track.tick + 1;
            track.from.set(next ? track.to : frame);
            track.pitchFrom = next ? track.pitchTo : pitch;
            track.to.set(frame);
            track.pitchTo = pitch;
            track.tick = tick;
            track.started = true;
        }
        track.seen = time;
        return new Pose(new Quaternionf(track.from).slerp(track.to, partial),
                Mth.lerp(partial, track.pitchFrom, track.pitchTo));
    }

    private static final class Track {
        final Quaternionf from = new Quaternionf();
        final Quaternionf to = new Quaternionf();
        float pitchFrom;
        float pitchTo;
        int tick;
        long seen;
        boolean started;
    }
}
