package rotp.core.api.stand;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A server game bus event posted once as a zeroing ability is about to rewind to its mark. Nothing of its own refuses it
 * any more, and nothing has changed yet; what goes back is planned right after. {@link ZeroingEvent} follows once the
 * rewind is done.
 *
 * <p>Who listens at which {@link net.neoforged.bus.api.EventPriority}, and only the first of them may cancel:</p>
 * <ul>
 * <li>HIGHEST: whoever does not let it happen, for the zeroing cannot touch them or what they did, cancels it. They only
 * ask and change nothing: another may cancel after them.</li>
 * <li>HIGH: whoever has to note or begin something before anything is taken back.</li>
 * <li>NORMAL: whoever keeps records of deeds of their own takes back what this user may take back, and the rewind starts
 * from the world as that leaves it.</li>
 * <li>LOWEST: whoever began something at HIGH ends it. No listener hears of a cancelled event, so nothing stays open.</li>
 * </ul>
 */
public final class ZeroingStartEvent extends Event implements ICancellableEvent {
	private final LivingEntity user;
	private final ServerLevel level;
	private final AABB region;
	private final long rewindPoint;
	private final Set<UUID> players;

	/** @param players see {@link #getPlayers} */
	public ZeroingStartEvent(LivingEntity user, ServerLevel level, AABB region, long rewindPoint, Set<UUID> players) {
		this.user = Objects.requireNonNull(user, "user");
		this.level = Objects.requireNonNull(level, "level");
		this.region = Objects.requireNonNull(region, "region");
		this.rewindPoint = rewindPoint;
		this.players = Set.copyOf(Objects.requireNonNull(players, "players"));
	}

	/**
	 * Server thread only.
	 *
	 * @param players see {@link #getPlayers}
	 * @return whether nobody has cancelled it
	 */
	public static boolean post(LivingEntity user, ServerLevel level, AABB region, long rewindPoint, Set<UUID> players) {
		return !NeoForge.EVENT_BUS.post(new ZeroingStartEvent(user, level, region, rewindPoint, players)).isCanceled();
	}

	/** For a zeroing that takes no players back. */
	public static boolean post(LivingEntity user, ServerLevel level, AABB region, long rewindPoint) {
		return post(user, level, region, rewindPoint, Set.of());
	}

	public LivingEntity getUser() {
		return user;
	}

	/** The players who go back, by UUID; those who are elsewhere by now or have logged off are among them. */
	public Set<UUID> getPlayers() {
		return players;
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
