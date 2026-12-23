package rotp.core.api.stand;

import java.util.Objects;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A server game bus notification posted once as a zeroing ability is about to rewind to its mark: nothing refuses it
 * any more, and what goes back is planned right after. Whoever keeps records of deeds of their own takes back here what
 * this user may take back, and the rewind starts from the world as that leaves it. They do so at the normal priority:
 * who has which items is looked at first and last of all. The event is informational and cannot be cancelled;
 * {@link ZeroingEvent} follows once the rewind is done.
 */
public final class ZeroingStartEvent extends Event {
	private final LivingEntity user;
	private final ServerLevel level;
	private final AABB region;
	private final long rewindPoint;

	public ZeroingStartEvent(LivingEntity user, ServerLevel level, AABB region, long rewindPoint) {
		this.user = Objects.requireNonNull(user, "user");
		this.level = Objects.requireNonNull(level, "level");
		this.region = Objects.requireNonNull(region, "region");
		this.rewindPoint = rewindPoint;
	}

	/** Server thread only. */
	public static void post(LivingEntity user, ServerLevel level, AABB region, long rewindPoint) {
		NeoForge.EVENT_BUS.post(new ZeroingStartEvent(user, level, region, rewindPoint));
	}

	public LivingEntity getUser() {
		return user;
	}

	public ServerLevel getLevel() {
		return level;
	}

	/** The mark's rewind bounds in {@link #getLevel()}. */
	public AABB getRegion() {
		return region;
	}

	/** The level's game time in ticks that the rewind goes back to: what was done in a later tick is undone. */
	public long getRewindPoint() {
		return rewindPoint;
	}
}
