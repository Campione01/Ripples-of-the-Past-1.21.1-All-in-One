package rotp.core.subsystems.creature.orders;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Small helpers the built-in orders share. */
final class OrderPlaces {
	/** How close a holding creature keeps to its point. */
	static final double HOLD_RADIUS = 1.5D;
	/** How close counts as arrived. */
	static final double ARRIVE_RADIUS = 2.0D;
	/** Path requests in a row that found no way, before an order gives up. */
	static final int UNREACHABLE_AFTER = 3;

	private OrderPlaces() {}

	static void putPoint(CompoundTag data, String key, Vec3 point) {
		CompoundTag tag = new CompoundTag();
		tag.putDouble("X", point.x);
		tag.putDouble("Y", point.y);
		tag.putDouble("Z", point.z);
		data.put(key, tag);
	}

	@Nullable
	static Vec3 getPoint(CompoundTag data, String key) {
		if (!data.contains(key, Tag.TAG_COMPOUND)) {
			return null;
		}
		CompoundTag tag = data.getCompound(key);
		return new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
	}
}
