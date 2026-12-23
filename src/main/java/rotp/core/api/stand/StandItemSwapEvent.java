package rotp.core.api.stand;

import java.util.Objects;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Posted on the server's game bus when a user presses the key that swaps items with their Stand, before the core looks at
 * either one's hands. A listener that cancels it has answered the press: the core then moves no item and shows no refusal,
 * also where a hand locked through {@link StandHeldItemLocks} would have refused. The Stand is alive, but it may be out of
 * its user's reach: a listener that hands something over asks StandItemInput#distanceCondition itself. Not posted for a
 * Stand that has no hands to hold things with ({@link StandEntity#canHoldItems}).
 */
public final class StandItemSwapEvent extends Event implements ICancellableEvent {
	private final LivingEntity user;
	private final StandEntity stand;

	private StandItemSwapEvent(LivingEntity user, StandEntity stand) {
		this.user = Objects.requireNonNull(user, "user");
		this.stand = Objects.requireNonNull(stand, "stand");
	}

	/** Posts one press, on the server; neither may be null. Whether a listener has answered it. */
	public static boolean post(LivingEntity user, StandEntity stand) {
		return NeoForge.EVENT_BUS.post(new StandItemSwapEvent(user, stand)).isCanceled();
	}

	/** Who pressed the key. Never null. */
	public LivingEntity getUser() {
		return user;
	}

	/** Their summoned Stand. Never null. */
	public StandEntity getStand() {
		return stand;
	}
}
