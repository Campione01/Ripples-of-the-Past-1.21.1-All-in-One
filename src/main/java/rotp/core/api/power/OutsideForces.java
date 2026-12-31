package rotp.core.api.power;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.outside.OutsideCommands;
import rotp.core.subsystems.outside.OutsideShow;

/**
 * Players whom commands sent by others and kills by other mods' code do not reach. What a Stand does to them is no such
 * thing: that is asked of {@link PowerEffectImmunity}. Players only, for an operator has to be able to clear away any
 * creature. The body of a protected player's Stand counts as the player, whom a kill of it would kill.
 * Server thread only.
 */
public final class OutsideForces {
	/** What is kept from a player; the larger one answers where two providers do. */
	public enum Shelter {
		/** Commands that harm, move or take away, and kills. Gifts, administration and words come through. */
		HARM,
		/** Every command that names them but words and the bookkeeping of data packs, and kills. */
		EVERYTHING
	}

	public interface Provider {
		/** Asked only when a command or a kill is about to reach this player. Null if it may. */
		@Nullable
		Shelter shelter(ServerPlayer player);

		/** Shows that something was kept from them. The core has seen to it that this is not called too often. */
		default void show(ServerPlayer player) {}
	}

	private record Entry(ResourceLocation owner, Provider provider) {}

	private static volatile List<Entry> providers = List.of();

	private OutsideForces() {}

	/** Once for each owner, in the constructor or the common setup of its mod. */
	public static synchronized void register(ResourceLocation owner, Provider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (providers.stream().anyMatch(entry -> entry.owner().equals(owner))) {
			throw new IllegalArgumentException("Duplicate provider of outside forces: " + owner);
		}
		List<Entry> updated = new ArrayList<>(providers);
		updated.add(new Entry(owner, provider));
		providers = List.copyOf(updated);
	}

	/** @return the player a force on this body would reach, themselves or as the user of this Stand; null for any other body */
	@Nullable
	public static ServerPlayer playerBehind(@Nullable Entity body) {
		return body instanceof ServerPlayer player ? player
				: body instanceof StandEntity stand && stand.getUser() instanceof ServerPlayer user ? user : null;
	}

	/** @return what is kept from this player now; null if nothing is */
	@Nullable
	public static Shelter shelterOf(@Nullable ServerPlayer player) {
		if (player == null) {
			return null;
		}
		Shelter most = null;
		for (Entry entry : providers) {
			Shelter shelter = entry.provider().shelter(player);
			if (shelter == Shelter.EVERYTHING) {
				return shelter;
			}
			if (shelter != null) {
				most = shelter;
			}
		}
		return most;
	}

	/** Whether a command runs now that this player has sent themselves: what it does to them is what they want. */
	public static boolean runsOwnCommand(ServerPlayer player) {
		return OutsideCommands.isOwn(player);
	}

	/** Something was kept from this player: whoever shelters them shows it, at most as often as {@link OutsideShow} lets them. */
	public static void kept(ServerPlayer player) {
		if (!OutsideShow.mayShow(player)) {
			return;
		}
		for (Entry entry : providers) {
			if (entry.provider().shelter(player) != null) {
				entry.provider().show(player);
			}
		}
	}
}
