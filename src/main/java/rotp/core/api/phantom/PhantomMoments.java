package rotp.core.api.phantom;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import rotp.core.core.JojoMod;
import rotp.core.network.s2c.PhantomMomentPayload;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Shows a recorded moment to one player as a phantom shortly before it comes again (Bites the Dust's fate, DESIGN-btd 13):
 * at the moment's recorded place, in a look, its clip played on the viewer's client one tick a client tick, so that the
 * moment itself shows a little before the real one. Each client shows at most 8 moments at once, the nearest. Nobody else
 * is told. Server thread.
 * <p>
 * Timing: the call is made {@code leadTicks} before the moment comes due. The viewer's client lets it appear {@code L}
 * ticks before that (its own setting, {@link #DEFAULT_LEAD_TICKS} by default, {@link #MIN_LEAD_TICKS} to
 * {@link #MAX_LEAD_TICKS}), or at once when the call came later than that; the clip plays from there, holds its last pose,
 * fades over the last 20 ticks and is gone when the moment comes due.
 */
public final class PhantomMoments {
	/** The gold of a fated moment (King Crimson's FATE_GOLD: gold body, amber rim). */
	public static final ResourceLocation GOLD = JojoMod.resLoc("fate_gold");
	public static final int DEFAULT_LEAD_TICKS = 60;
	public static final int MIN_LEAD_TICKS = 40;
	public static final int MAX_LEAD_TICKS = 200;
	/** The longest a call may come before its moment. */
	public static final int MAX_CALL_AHEAD_TICKS = 6000;

	private static final Set<ResourceLocation> LOOKS = new CopyOnWriteArraySet<>(Set.of(GOLD));

	private PhantomMoments() {}

	/**
	 * Makes a look known on both sides; its client half registers the colours (PhantomLook#register on the client).
	 * Call it at the setup of the mod, on both sides.
	 */
	public static void registerLook(ResourceLocation look) {
		LOOKS.add(Objects.requireNonNull(look, "look"));
	}

	public static boolean isLook(ResourceLocation look) {
		return look != null && LOOKS.contains(look);
	}

	/**
	 * Sends the moment to the viewer alone.
	 *
	 * @param leadTicks how many ticks from now the moment comes due, 1 to {@link #MAX_CALL_AHEAD_TICKS}
	 * @return false, with nothing sent, for a look that is not registered, a lead out of range, a viewer who is gone, or a
	 *         moment of another level than his
	 */
	public static boolean show(ServerPlayer viewer, PhantomMoment moment, ResourceLocation look, int leadTicks) {
		Objects.requireNonNull(viewer, "viewer");
		Objects.requireNonNull(moment, "moment");
		if (!isLook(look) || leadTicks < 1 || leadTicks > MAX_CALL_AHEAD_TICKS || viewer.isRemoved() || viewer.connection == null
				|| viewer.hasDisconnected() || !viewer.level().dimension().equals(moment.dimension())) {
			return false;
		}
		PacketDistributor.sendToPlayer(viewer, new PhantomMomentPayload(moment, look, leadTicks));
		return true;
	}
}
