package rotp.core.api.phantom;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

import rotp.core.core.JojoMod;
import rotp.core.network.s2c.PhantomMomentPayload;
import rotp.core.network.s2c.PhantomWithdrawPayload;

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
 * <p>
 * A moment that will not come after all is taken back with {@link #withdraw} or {@link #withdrawAll}: its phantom goes
 * at once, wherever its clip is.
 */
public final class PhantomMoments {
	/** The gold of a fated moment (King Crimson's FATE_GOLD: gold body, amber rim). */
	public static final ResourceLocation GOLD = JojoMod.resLoc("fate_gold");
	public static final int DEFAULT_LEAD_TICKS = 60;
	public static final int MIN_LEAD_TICKS = 40;
	public static final int MAX_LEAD_TICKS = 200;
	/** The longest a call may come before its moment. */
	public static final int MAX_CALL_AHEAD_TICKS = 6000;
	/** The source of a moment shown with no source of its own. */
	public static final UUID NO_SOURCE = new UUID(0L, 0L);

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
	 * Sends the moment to the viewer alone, under an id of its own and {@link #NO_SOURCE}: it cannot be taken back.
	 *
	 * @param leadTicks how many ticks from now the moment comes due, 1 to {@link #MAX_CALL_AHEAD_TICKS}
	 * @return false, with nothing sent, for a look that is not registered, a lead out of range, a viewer who is gone, or a
	 *         moment of another level than his
	 */
	public static boolean show(ServerPlayer viewer, PhantomMoment moment, ResourceLocation look, int leadTicks) {
		return show(viewer, moment, look, leadTicks, UUID.randomUUID(), NO_SOURCE);
	}

	/**
	 * Sends the moment to the viewer alone, to be taken back if it will not come after all.
	 *
	 * @param leadTicks how many ticks from now the moment comes due, 1 to {@link #MAX_CALL_AHEAD_TICKS}
	 * @param id        the moment's id, for {@link #withdraw}
	 * @param source    what the moment belongs to (a fate's session), for {@link #withdrawAll}
	 * @return false, with nothing sent, for a look that is not registered, a lead out of range, a viewer who is gone, or a
	 *         moment of another level than his
	 */
	public static boolean show(ServerPlayer viewer, PhantomMoment moment, ResourceLocation look, int leadTicks, UUID id,
			UUID source) {
		Objects.requireNonNull(viewer, "viewer");
		Objects.requireNonNull(moment, "moment");
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(source, "source");
		if (!isLook(look) || leadTicks < 1 || leadTicks > MAX_CALL_AHEAD_TICKS || gone(viewer)
				|| !viewer.level().dimension().equals(moment.dimension())) {
			return false;
		}
		PacketDistributor.sendToPlayer(viewer, new PhantomMomentPayload(moment, look, leadTicks, id, source));
		return true;
	}

	/**
	 * Takes the moment of this id back from the viewer's client: its phantom is gone at once, also in the middle of its
	 * clip. A moment that has come due, or that he was never sent, makes no difference.
	 *
	 * @return false, with nothing sent, for a viewer who is gone
	 */
	public static boolean withdraw(ServerPlayer viewer, UUID id) {
		Objects.requireNonNull(id, "id");
		if (gone(viewer)) {
			return false;
		}
		PacketDistributor.sendToPlayer(viewer, new PhantomWithdrawPayload(id, false));
		return true;
	}

	/**
	 * Takes every moment of this source back from the viewer's client, as {@link #withdraw} takes one.
	 *
	 * @return false, with nothing sent, for a viewer who is gone
	 */
	public static boolean withdrawAll(ServerPlayer viewer, UUID source) {
		Objects.requireNonNull(source, "source");
		if (gone(viewer)) {
			return false;
		}
		PacketDistributor.sendToPlayer(viewer, new PhantomWithdrawPayload(source, true));
		return true;
	}

	private static boolean gone(ServerPlayer viewer) {
		Objects.requireNonNull(viewer, "viewer");
		return viewer.isRemoved() || viewer.connection == null || viewer.hasDisconnected();
	}
}
