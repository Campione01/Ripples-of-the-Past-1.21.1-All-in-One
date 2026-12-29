package rotp.addons.lonesomeme.travel;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import rotp.addons.lonesomeme.rope.RopeCurve;

/**
 * The way of a journey along the rope, as the rope lay at the press: where the rope is and where the body's feet are, read
 * at the same places, which are at even distances for the feet. Places go from 0 at the hand to 1 at the hook.
 */
public final class RopePath {
	private static final int MAX_POINTS = RopeCurve.MAX_NODES;
	private static final int FLOATS_PER_POINT = 6;
	private static final String ROPE_POINT_KEY = "RopePoint";
	private static final String FEET_POINT_KEY = "FeetPoint";

	private final Vec3[] rope;
	private final Vec3[] feet;

	private RopePath(Vec3[] rope, Vec3[] feet) {
		this.rope = rope;
		this.feet = feet;
	}

	/** Both lines have the same number of points, two at least, and are read again at even distances of the feet. */
	static RopePath of(Vec3[] rope, Vec3[] feet) {
		double[] reached = reached(feet);
		int points = pointsFor(reached[reached.length - 1]);
		return new RopePath(evenly(rope, reached, points), evenly(feet, reached, points));
	}

	static RopePath straight(Vec3 hand, Vec3 hook, Vec3 feetStart, Vec3 feetEnd) {
		return new RopePath(new Vec3[] {hand, hook}, new Vec3[] {feetStart, feetEnd});
	}

	/** The same line with its points at even distances, no more of them than a path may have. */
	static Vec3[] evenly(Vec3[] line) {
		double[] reached = reached(line);
		return evenly(line, reached, pointsFor(reached[reached.length - 1]));
	}

	/** Where a place is on a line of two points at least: 0 its first, 1 its last, by the length of the line between them. */
	public static Vec3 along(Vec3[] line, double place) {
		return at(evenly(line), place);
	}

	private static int pointsFor(double lengthBlocks) {
		return Mth.clamp((int) Math.ceil(lengthBlocks / RopeCurve.SEGMENT_BLOCKS) + 1, 2, MAX_POINTS);
	}

	// how far along the line each of its points is, in blocks
	private static double[] reached(Vec3[] line) {
		double[] reached = new double[line.length];
		for (int i = 1; i < line.length; i++) {
			reached[i] = reached[i - 1] + line[i].distanceTo(line[i - 1]);
		}
		return reached;
	}

	private static Vec3[] evenly(Vec3[] line, double[] reached, int points) {
		Vec3[] even = new Vec3[points];
		int from = 0;
		for (int i = 0; i < points; i++) {
			double wanted = reached[reached.length - 1] * i / (points - 1);
			while (from < line.length - 2 && reached[from + 1] < wanted) from++;
			double part = reached[from + 1] - reached[from];
			even[i] = part < 1.0E-9 ? line[from]
					: line[from].lerp(line[from + 1], Mth.clamp((wanted - reached[from]) / part, 0.0, 1.0));
		}
		even[0] = line[0];
		even[points - 1] = line[line.length - 1];
		return even;
	}

	Vec3 ropeAt(double place) { return at(rope, place); }
	Vec3 feetAt(double place) { return at(feet, place); }

	private static Vec3 at(Vec3[] line, double place) {
		double along = Mth.clamp(place, 0.0, 1.0) * (line.length - 1);
		int from = Math.min((int) along, line.length - 2);
		return line[from].lerp(line[from + 1], along - from);
	}

	/** The way of the feet, in blocks. */
	double length() {
		double[] reached = reached(feet);
		return reached[reached.length - 1];
	}

	Vec3[] feet() { return feet; }

	/** Points relative to where the feet start; a null path is written as one of no points. */
	static void write(FriendlyByteBuf buf, @Nullable RopePath path, Vec3 feetStart) {
		buf.writeVarInt(path == null ? 0 : path.feet.length);
		if (path == null) return;
		for (int i = 0; i < path.feet.length; i++) {
			writeOffset(buf, path.rope[i].subtract(feetStart));
			writeOffset(buf, path.feet[i].subtract(feetStart));
		}
	}

	/** Null for a path of no points and for one that is broken: too many points, too few bytes, or a place that is no place. */
	static @Nullable RopePath read(FriendlyByteBuf buf, Vec3 feetStart) {
		if (!buf.isReadable()) return null;
		int points = buf.readVarInt();
		if (points < 2 || points > MAX_POINTS || buf.readableBytes() < points * FLOATS_PER_POINT * Float.BYTES) return null;
		Vec3[] rope = new Vec3[points];
		Vec3[] feet = new Vec3[points];
		for (int i = 0; i < points; i++) {
			rope[i] = readOffset(buf).add(feetStart);
			feet[i] = readOffset(buf).add(feetStart);
		}
		return allFinite(rope) && allFinite(feet) ? new RopePath(rope, feet) : null;
	}

	ListTag save() {
		var list = new ListTag();
		for (int i = 0; i < feet.length; i++) {
			var point = new CompoundTag();
			point.put(ROPE_POINT_KEY, saveVec(rope[i]));
			point.put(FEET_POINT_KEY, saveVec(feet[i]));
			list.add(point);
		}
		return list;
	}

	/** Null for a save without a path and for a broken one. */
	static @Nullable RopePath load(ListTag list) {
		if (list.size() < 2 || list.size() > MAX_POINTS) return null;
		Vec3[] rope = new Vec3[list.size()];
		Vec3[] feet = new Vec3[list.size()];
		for (int i = 0; i < list.size(); i++) {
			var ropeTag = list.getCompound(i).getList(ROPE_POINT_KEY, Tag.TAG_DOUBLE);
			var feetTag = list.getCompound(i).getList(FEET_POINT_KEY, Tag.TAG_DOUBLE);
			if (ropeTag.size() != 3 || feetTag.size() != 3) return null;
			rope[i] = new Vec3(ropeTag.getDouble(0), ropeTag.getDouble(1), ropeTag.getDouble(2));
			feet[i] = new Vec3(feetTag.getDouble(0), feetTag.getDouble(1), feetTag.getDouble(2));
		}
		return allFinite(rope) && allFinite(feet) ? new RopePath(rope, feet) : null;
	}

	private static ListTag saveVec(Vec3 vec) {
		var tag = new ListTag();
		tag.add(DoubleTag.valueOf(vec.x));
		tag.add(DoubleTag.valueOf(vec.y));
		tag.add(DoubleTag.valueOf(vec.z));
		return tag;
	}

	private static void writeOffset(FriendlyByteBuf buf, Vec3 offset) {
		buf.writeFloat((float) offset.x);
		buf.writeFloat((float) offset.y);
		buf.writeFloat((float) offset.z);
	}

	private static Vec3 readOffset(FriendlyByteBuf buf) {
		return new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
	}

	private static boolean allFinite(Vec3[] line) {
		for (Vec3 point : line) {
			if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)) return false;
		}
		return true;
	}
}
