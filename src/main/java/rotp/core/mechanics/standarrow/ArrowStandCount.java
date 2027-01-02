package rotp.core.mechanics.standarrow;

import java.util.Map;
import java.util.WeakHashMap;

import rotp.core.network.s2c.ArrowStandCountPacket;
import rotp.core.powersystem.standpower.StandUtil;

import net.minecraft.SharedConstants;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The number in an Arrow's tooltip. Only the server knows what an Arrow could give now ({@link StandUtil#countArrowStands}),
 * so the client asks for it while it shows such a tooltip ({@code ClientArrowStandCount}).
 */
public final class ArrowStandCount {
	/** The client asks, and the server counts, at most once in this time. */
	public static final int SECONDS_BETWEEN_ANSWERS = 1;
	private static final int TICKS_BETWEEN_ANSWERS = SECONDS_BETWEEN_ANSWERS * SharedConstants.TICKS_PER_SECOND;

	private record Answer(int atTick, int count) {}

	// server thread only; a player who left is let go with their entity
	private static final Map<ServerPlayer, Answer> LAST_ANSWERS = new WeakHashMap<>();

	private ArrowStandCount() {}

	/** A question before its time is dropped, and nothing is sent to a client that has the number already. Server side. */
	public static void answer(ServerPlayer player) {
		int now = player.server.getTickCount();
		Answer last = LAST_ANSWERS.get(player);
		if (last != null && now >= last.atTick && now - last.atTick < TICKS_BETWEEN_ANSWERS) {
			return;
		}
		int count = StandUtil.countArrowStands(player);
		LAST_ANSWERS.put(player, new Answer(now, count));
		if (last == null || last.count != count) {
			PacketDistributor.sendToPlayer(player, new ArrowStandCountPacket(count));
		}
	}
}
