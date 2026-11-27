package rotp.core.api.stand;

import java.util.Objects;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A server game bus notification posted after a zeroing ability has successfully rewound its mark.
 * The region is the mark's rewind bounds in the supplied level. The event is informational and cannot be cancelled.
 */
public final class ZeroingEvent extends Event {
	private final LivingEntity user;
	private final ServerLevel level;
	private final AABB region;
	private final boolean automatic;

	public ZeroingEvent(LivingEntity user, ServerLevel level, AABB region, boolean automatic) {
		this.user = Objects.requireNonNull(user, "user");
		this.level = Objects.requireNonNull(level, "level");
		this.region = Objects.requireNonNull(region, "region");
		this.automatic = automatic;
	}

	public static void post(LivingEntity user, ServerLevel level, AABB region, boolean automatic) {
		NeoForge.EVENT_BUS.post(new ZeroingEvent(user, level, region, automatic));
	}

	public LivingEntity getUser() {
		return user;
	}

	public ServerLevel getLevel() {
		return level;
	}

	public AABB getRegion() {
		return region;
	}

	public boolean isAutomatic() {
		return automatic;
	}
}
