package rotp.core.api.time.event;

import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;

/**
 * Posted on the game bus by a rewind (Gold Experience Requiem's Return to Zero, Bites the Dust, Mandom) on the server
 * right after it has put things back, so that every time ability that began after the rewind's point inside its region
 * can end (rule G1); older ones go on. The core ends its time stops that began after the point and meet the region,
 * but those of a user the rewind did not reach ({@link #sparesTimeAbilityOf}); a time erase's add-on ends its erases the
 * same way. Not cancelable: the rewind has happened.
 */
public class RewindAppliedEvent extends Event {
	@Nullable private final LivingEntity rewinder;
	private final ServerLevel level;
	private final long rewindPoint;
	private final AABB region;
	private final ResourceLocation source;
	private final Set<UUID> excluded;
	private final Set<UUID> sparedTimeUsers;

	public RewindAppliedEvent(@Nullable LivingEntity rewinder, ServerLevel level, long rewindPoint, AABB region,
			ResourceLocation source) {
		this(rewinder, level, rewindPoint, region, source, Set.of());
	}

	public RewindAppliedEvent(@Nullable LivingEntity rewinder, ServerLevel level, long rewindPoint, AABB region,
			ResourceLocation source, Set<UUID> excluded) {
		this(rewinder, level, rewindPoint, region, source, excluded, Set.of());
	}

	public RewindAppliedEvent(@Nullable LivingEntity rewinder, ServerLevel level, long rewindPoint, AABB region,
			ResourceLocation source, Set<UUID> excluded, Set<UUID> sparedTimeUsers) {
		this.rewinder = rewinder;
		this.level = level;
		this.rewindPoint = rewindPoint;
		this.region = region;
		this.source = source;
		this.excluded = Set.copyOf(excluded);
		this.sparedTimeUsers = Set.copyOf(sparedTimeUsers);
	}

	public static void post(@Nullable LivingEntity rewinder, ServerLevel level, long rewindPoint, AABB region,
			ResourceLocation source) {
		post(rewinder, level, rewindPoint, region, source, Set.of());
	}

	public static void post(@Nullable LivingEntity rewinder, ServerLevel level, long rewindPoint, AABB region,
			ResourceLocation source, Set<UUID> excluded) {
		post(rewinder, level, rewindPoint, region, source, excluded, Set.of());
	}

	public static void post(@Nullable LivingEntity rewinder, ServerLevel level, long rewindPoint, AABB region,
			ResourceLocation source, Set<UUID> excluded, Set<UUID> sparedTimeUsers) {
		NeoForge.EVENT_BUS.post(new RewindAppliedEvent(rewinder, level, rewindPoint, region, source, excluded,
				sparedTimeUsers));
	}

	/** Who rewound, if anyone. */
	@Nullable
	public LivingEntity getRewinder() {
		return rewinder;
	}

	public ServerLevel getLevel() {
		return level;
	}

	/** The level's game time the rewind went back to (the mark, the marker, the sample). */
	public long getRewindPoint() {
		return rewindPoint;
	}

	/** The rewound region. */
	public AABB getRegion() {
		return region;
	}

	/** The ability that rewound, e.g. rotp_ger:return_to_zero. */
	public ResourceLocation getSource() {
		return source;
	}

	/** This rewind as the one who asks {@link TimeImmunities}. */
	public Rewinder asRewinder() {
		return new Rewinder(source, rewinder != null ? rewinder.getUUID() : null);
	}

	/** Whether the rewind explicitly left this entity outside its restore. */
	public boolean isExcluded(Entity entity) {
		return excluded.contains(entity.getUUID());
	}

	/**
	 * Whether the rewind did not reach this entity's time ability: a time stop it holds, begun after the rewind's point
	 * inside the region, goes on all the same. Return to Zero reaches only the stopper within its Requiem's range, and
	 * no rewind reaches somebody whom {@link TimeImmunities} exempts from it.
	 */
	public boolean sparesTimeAbilityOf(Entity user) {
		return sparedTimeUsers.contains(user.getUUID())
				|| TimeImmunities.exemptFromRewind(user, rewindPoint, asRewinder());
	}
}
