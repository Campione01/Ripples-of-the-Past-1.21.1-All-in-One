package rotp.core.api.entity;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Keys in a player's persistent data that go over to the new player the game makes without a death, as when they leave
 * the End for the first time. The game itself hands over only "PlayerPersisted", and that after a death too.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class PlayerDataCarryOver {
	private static final Set<String> KEYS = new CopyOnWriteArraySet<>();

	private PlayerDataCarryOver() {}

	/**
	 * Names top-level keys of the persistent data that go over with their values. Call while the mod is made or in common
	 * setup; naming a key again does nothing. Not for what belongs to the old player or to the place left behind, such as
	 * the UUID of an entity there or a speed kept to be put back. A module's own listener of the clone event comes later
	 * and may still take a key away, unless it has the highest priority itself.
	 *
	 * @param keys exact names, no patterns, never null
	 * @throws IllegalArgumentException if one is blank; none of them is named then
	 */
	public static void register(String... keys) {
		List<String> named = List.of(keys);
		if (named.stream().anyMatch(String::isBlank)) {
			throw new IllegalArgumentException("Keys of a player's persistent data must not be blank");
		}
		KEYS.addAll(named);
	}

	@ApiStatus.Internal
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onPlayerClone(PlayerEvent.Clone event) {
		if (event.isWasDeath()) {
			return;
		}
		CompoundTag old = event.getOriginal().getPersistentData();
		for (String key : KEYS) {
			Tag value = old.get(key);
			if (value != null) {
				event.getEntity().getPersistentData().put(key, value.copy());
			}
		}
	}
}
