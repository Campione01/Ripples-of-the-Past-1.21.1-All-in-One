package rotp.addons.ger.state;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The way one being has gone since the mark. However long the mark stands, it keeps at most {@link #MAX_PLACES} places of the
 * whole way: when they are full every second one goes, and from then on it looks half as often.
 */
final class GerRtzPath {
    static final int FIRST_SPACING_TICKS = 2;
    static final int MAX_PLACES = 400;
    /** A mark up to this old is walked back whole and at its own speed. */
    static final int WHOLE_WAY_TICKS = 200;
    /** An older way leaves out what comes back to within this distance of itself. */
    private static final double LOOP_BLOCKS = 2.0D;
    private static final double STEP_BLOCKS = 0.5D;
    private static final int COORDINATES = 3;
    private static final int ANGLES = 2;

    private final Vec3 origin;
    // from the origin, so that a float is exact to far less than a pixel anywhere in the square
    private float[] places = new float[16 * COORDINATES];
    private byte[] turns = new byte[16 * ANGLES];
    private int size;
    private int spacingTicks = FIRST_SPACING_TICKS;

    GerRtzPath(Vec3 origin) {
        this.origin = origin;
    }

    /** @param ticksSinceMark asked at every multiple of {@link #FIRST_SPACING_TICKS} */
    void note(Entity being, long ticksSinceMark) {
        if (ticksSinceMark % spacingTicks != 0L) {
            return;
        }
        if (size == MAX_PLACES) {
            keepEverySecond();
        }
        if (size * COORDINATES == places.length) {
            int room = Math.min(MAX_PLACES, size * 2);
            places = Arrays.copyOf(places, room * COORDINATES);
            turns = Arrays.copyOf(turns, room * ANGLES);
        }
        places[size * COORDINATES] = (float) (being.getX() - origin.x);
        places[size * COORDINATES + 1] = (float) (being.getY() - origin.y);
        places[size * COORDINATES + 2] = (float) (being.getZ() - origin.z);
        turns[size * ANGLES] = GhostPose.packAngle(being.getYRot());
        turns[size * ANGLES + 1] = GhostPose.packAngle(being.getXRot());
        size++;
    }

    private void keepEverySecond() {
        int kept = (size + 1) / 2;
        for (int index = 1; index < kept; index++) {
            System.arraycopy(places, index * 2 * COORDINATES, places, index * COORDINATES, COORDINATES);
            System.arraycopy(turns, index * 2 * ANGLES, turns, index * ANGLES, ANGLES);
        }
        size = kept;
        spacingTicks *= 2;
    }

    /**
     * From where it stands now to where it stood at the mark, each step as long as the next.
     *
     * @param ticksSinceMark how old the mark is: past {@link #WHOLE_WAY_TICKS} the loops of the way are left out
     */
    List<GhostPose> back(Entity being, long ticksSinceMark) {
        List<GhostPose> way = new ArrayList<>(size + 1);
        way.add(GhostPose.of(being));
        if (ticksSinceMark <= WHOLE_WAY_TICKS) {
            for (int index = size - 1; index >= 0; index--) {
                way.add(pose(index));
            }
            return way;
        }
        double[] gone = new double[size + 1];
        for (int index = 1; index < size; index++) {
            gone[index] = gone[index - 1] + Math.sqrt(distanceSqr(index - 1, places[index * COORDINATES],
                    places[index * COORDINATES + 1], places[index * COORDINATES + 2]));
        }
        Vec3 at = being.position().subtract(origin);
        gone[size] = size == 0 ? 0.0D : gone[size - 1] + Math.sqrt(distanceSqr(size - 1, at.x, at.y, at.z));
        int index = size;
        while (index > 0) {
            index = beforeTheLoop(at, index, gone);
            GhostPose pose = pose(index);
            way.add(pose);
            at = pose.position().subtract(origin);
        }
        return inEvenSteps(way);
    }

    /** The earliest place near this one from which it has come here by a detour, else simply the one before it. */
    private int beforeTheLoop(Vec3 at, int here, double[] gone) {
        for (int index = 0; index < here - 1; index++) {
            if (gone[here] - gone[index] <= 2.0D * LOOP_BLOCKS) {
                break;
            }
            if (distanceSqr(index, at.x, at.y, at.z) <= LOOP_BLOCKS * LOOP_BLOCKS) {
                return index;
            }
        }
        return here - 1;
    }

    private double distanceSqr(int index, double x, double y, double z) {
        double dx = places[index * COORDINATES] - x;
        double dy = places[index * COORDINATES + 1] - y;
        double dz = places[index * COORDINATES + 2] - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** The same way in steps of half a block, or of one length more where that would be too many. */
    private static List<GhostPose> inEvenSteps(List<GhostPose> way) {
        double length = 0.0D;
        for (int index = 1; index < way.size(); index++) {
            length += way.get(index - 1).position().distanceTo(way.get(index).position());
        }
        int steps = Mth.clamp(Mth.ceil(length / STEP_BLOCKS), 1, MAX_PLACES);
        List<GhostPose> even = new ArrayList<>(steps + 1);
        even.add(way.getFirst());
        int part = 1;
        double before = 0.0D;
        for (int step = 1; step < steps; step++) {
            double wanted = length * step / steps;
            double partLength = way.get(part - 1).position().distanceTo(way.get(part).position());
            while (before + partLength < wanted && part < way.size() - 1) {
                before += partLength;
                part++;
                partLength = way.get(part - 1).position().distanceTo(way.get(part).position());
            }
            float share = partLength > 0.0D ? (float) ((wanted - before) / partLength) : 0.0F;
            even.add(way.get(part - 1).towards(way.get(part), share));
        }
        even.add(way.getLast());
        return even;
    }

    private GhostPose pose(int index) {
        return new GhostPose(
                origin.add(places[index * COORDINATES], places[index * COORDINATES + 1], places[index * COORDINATES + 2]),
                GhostPose.unpackAngle(turns[index * ANGLES]),
                GhostPose.unpackAngle(turns[index * ANGLES + 1]));
    }

    /** At most so many of these, evenly over all of them, the first and the last always among them. */
    static List<GhostPose> evenly(List<GhostPose> way, int most) {
        if (way.size() <= most) {
            return List.copyOf(way);
        }
        List<GhostPose> kept = new ArrayList<>(most);
        for (int index = 0; index < most; index++) {
            kept.add(way.get((int) ((long) index * (way.size() - 1) / (most - 1))));
        }
        return kept;
    }
}
