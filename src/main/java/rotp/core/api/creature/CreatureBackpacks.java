package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.creature.CreatureBackpack;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;

/**
 * Followers' backpacks: an add-on says how many slots a creature of its gets (by its size and kind; 0 for none), the
 * core keeps the items with the creature (attachment {@code jojo_ripples:creature_backpack}, saved), shows them on its
 * panel to its owner, fills them in PICKUP mode, and drops them where the creature dies or turns back.
 */
public final class CreatureBackpacks {
	public static final int MAX_SLOTS = 54;
	private static final Map<ResourceLocation, ToIntFunction<Mob>> SIZES = new ConcurrentHashMap<>();

	private CreatureBackpacks() {}

	/** Both sides, in the mod constructor: the first provider giving a creature more than 0 slots decides. */
	public static void register(ResourceLocation id, ToIntFunction<Mob> slots) {
		if (SIZES.putIfAbsent(Objects.requireNonNull(id, "id"), Objects.requireNonNull(slots, "slots")) != null) {
			throw new IllegalStateException("Duplicate creature backpack provider: " + id);
		}
	}

	/** The creature's backpack slots: whole rows of 9, at most 54; 0 for none. */
	public static int slots(Mob mob) {
		for (ToIntFunction<Mob> provider : SIZES.values()) {
			int slots = provider.applyAsInt(mob);
			if (slots > 0) {
				return Math.min(MAX_SLOTS, (slots + 8) / 9 * 9);
			}
		}
		return 0;
	}

	public static boolean has(Mob mob) {
		return slots(mob) > 0;
	}

	/** The creature's backpack, sized to its slots now (what a shrunk one no longer holds falls where it stands). */
	public static Container items(Mob mob) {
		CreatureBackpack backpack = mob.getData(ModDataAttachmentTypes.CREATURE_BACKPACK);
		backpack.resize(mob, slots(mob));
		return backpack.items();
	}

	/** Drops everything the creature carries where it stands (its death, its turning back). */
	public static void dropAll(Mob mob) {
		CreatureBackpack backpack = mob.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_BACKPACK);
		if (backpack != null && !mob.level().isClientSide()) {
			backpack.dropAll(mob);
		}
	}
}
