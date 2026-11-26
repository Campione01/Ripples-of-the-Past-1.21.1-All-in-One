package rotp.core.api.stand;

import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * Stand types that hold an oxygen reserve for their user while they are out (the owner, R773): under water the user
 * breathes from it before his own air, it gives his own air back while that is not full, and it refills while he is out
 * of the water with full air. The size is the server's standOxygenTankTicks; the HUD draws the reserve as a row of ten
 * bubbles above the vanilla air bubbles, in the vanilla bubble's light and shade recoloured to the registered colour.
 * The core registers its The World (every skin) in gold; an add-on registers its own Stand types, from its mod
 * construction or common setup. Both sides read the registry, so register on both.
 */
public final class StandOxygenTanks {
	/** The World's skin colour, the core's own registration. */
	public static final int THE_WORLD_GOLD = 0xFFD800;

	private static final Map<ResourceLocation, Integer> COLORS = new ConcurrentHashMap<>();

	private StandOxygenTanks() {}

	/**
	 * Gives the Stand type with this id an oxygen reserve. {@code bubbleColor} is the RGB the reserve's bubbles take
	 * (any alpha is ignored); registering an id again replaces its colour.
	 */
	public static void register(ResourceLocation standTypeId, int bubbleColor) {
		COLORS.put(Objects.requireNonNull(standTypeId, "standTypeId"), bubbleColor & 0xFFFFFF);
	}

	/** Takes the reserve back from the Stand type; true if it had one. */
	public static boolean unregister(ResourceLocation standTypeId) {
		return standTypeId != null && COLORS.remove(standTypeId) != null;
	}

	public static boolean has(@Nullable ResourceLocation standTypeId) {
		return standTypeId != null && COLORS.containsKey(standTypeId);
	}

	public static OptionalInt bubbleColor(@Nullable ResourceLocation standTypeId) {
		Integer color = standTypeId != null ? COLORS.get(standTypeId) : null;
		return color != null ? OptionalInt.of(color) : OptionalInt.empty();
	}
}
