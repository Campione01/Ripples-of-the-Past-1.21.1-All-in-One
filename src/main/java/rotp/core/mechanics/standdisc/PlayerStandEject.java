package rotp.core.mechanics.standdisc;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions.Result;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * A player's own Stand onto its disc, asked from the Stand info page (JojoModConfig playersCanEjectStandDisc). The server
 * checks everything again, as for the Stand Eject item, and refuses a borrowed Stand as dropStandDisc does: its one disc
 * is the lender's. A request within DEBOUNCE_TICKS of the player's last one is dropped.
 */
public final class PlayerStandEject {
	public static final ResourceLocation SOURCE = JojoMod.resLoc("player_eject");
	public static final int DEBOUNCE_TICKS = 10;
	private static final String TEXT = "jojo_ripples.stand_eject.";
	// server thread only; a player who left is let go with his entity
	private static final Map<ServerPlayer, Integer> LAST_REQUEST = new WeakHashMap<>();

	private PlayerStandEject() {}

	public enum Outcome {
		EJECTED(null),
		REPEATED(null),
		DISABLED("disabled"),
		DEAD(null),
		NO_STAND("no_stand"),
		CHANGED("changed"),
		LOAN("loan"),
		FROZEN("frozen"),
		HELD("held");

		@Nullable
		private final String text;

		Outcome(@Nullable String text) {
			this.text = text;
		}

		/** Why there is no disc, for the action bar; none when there is one, for a repeat and for a dead player. */
		@Nullable
		public Component message() {
			return text != null ? Component.translatable(TEXT + text) : null;
		}
	}

	/** The packet's answer: the request, then its refusal. */
	public static void answer(ServerPlayer player, ResourceLocation standId) {
		Component message = request(player, standId).message();
		if (message != null) {
			player.displayClientMessage(message, true);
		}
	}

	/** {@code standId}: the Stand the player saw on the page, so a Stand that changed meanwhile stays. */
	public static Outcome request(ServerPlayer player, ResourceLocation standId) {
		int now = player.server.getTickCount();
		Integer last = LAST_REQUEST.put(player, now);
		if (last != null && now >= last && now - last < DEBOUNCE_TICKS) {
			return Outcome.REPEATED;
		}
		if (!JojoModConfig.getCommonConfigInstance(false).playersCanEjectStandDisc.get()) {
			return Outcome.DISABLED;
		}
		if (!player.isAlive()) {
			return Outcome.DEAD;
		}
		StandPower power = StandPower.get(player);
		ResourceLocation current = power != null && power.hasPower()
				? power.getStandInstance().map(StandInstance::getStandId).orElse(null) : null;
		if (current == null) {
			return Outcome.NO_STAND;
		}
		if (!current.equals(standId)) {
			return Outcome.CHANGED;
		}
		if (power.temporaryLoanId() != null) {
			return Outcome.LOAN;
		}
		if (TimeStopState.shouldFreezeOnServer(player) || EntityTimeRates.isPersonallyFrozen(player)) {
			return Outcome.FROZEN;
		}
		Result result = StandDiscEject.eject(power, player, new TransitionContext(SOURCE, player));
		if (result.applied()) {
			return Outcome.EJECTED;
		}
		return result.status() == Status.NO_STAND ? Outcome.NO_STAND : Outcome.HELD;
	}
}
