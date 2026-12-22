package rotp.core.api.loot;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * A setting for how often something is found. A loot table or a global loot modifier takes it with the condition
 * {@code jojo_ripples:configured_chance}: {@code setting} is the id registered here, and {@code chance} the chance (0 to 1)
 * while the player has not changed the setting, so a data pack still has its say. {@code chance} is one number, as in
 * {@code minecraft:random_chance}, or with an {@code enchantment} a list by its level, as in {@code minecraft:table_bonus}; a
 * changed setting then replaces the first number, and the others keep their proportion to it.
 */
public final class LootChanceSettings {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Map<ResourceLocation, Setting> REGISTERED = new ConcurrentHashMap<>();
	private static final Set<ResourceLocation> UNKNOWN = ConcurrentHashMap.newKeySet();

	private LootChanceSettings() {}

	/**
	 * Call from the mod's constructor. The setting is read at every roll, so it needs no restart.
	 *
	 * @param always the setting's number for a certain find: 100 for a percentage, 1 for a fraction
	 * @throws IllegalStateException if the id is already registered
	 */
	public static void register(ResourceLocation id, ModConfigSpec.ConfigValue<Double> chance, double always) {
		if (REGISTERED.putIfAbsent(id, new Setting(chance, always)) != null) {
			throw new IllegalStateException("Duplicate loot chance setting: " + id);
		}
	}

	/** The chance now, from 0 to 1, of a find whose file holds {@code fileChance}. */
	public static double chance(ResourceLocation id, double fileChance) {
		Setting setting = REGISTERED.get(id);
		if (setting == null) {
			if (UNKNOWN.add(id)) {
				LOGGER.warn("No loot chance setting is registered as {}; the file's own chance is used", id);
			}
			return fileChance;
		}
		double value = setting.chance.get();
		return value == setting.chance.getDefault() ? fileChance : value / setting.always;
	}

	private record Setting(ModConfigSpec.ConfigValue<Double> chance, double always) {}
}
