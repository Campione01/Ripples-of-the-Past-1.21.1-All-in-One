package rotp.core.api.creature;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentSkipListMap;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/**
 * Slots for what a follower wears, on its owner's panel ({@link CreaturePanels}) under the creature itself. An add-on
 * registers a slot for the creatures that can wear its item; the item stays where the add-on keeps it (the creature's
 * equipment, its own data), and the core only shows it and passes the moves on, so nothing is lost without the add-on.
 * Shown while the owner is within {@link CreaturePanels#BACKPACK_REACH}, like the backpack.
 */
public final class CreatureWornSlots {
	/** The most slots one creature's panel shows, the first by id. */
	public static final int MAX_SHOWN = 4;
	private static final Map<ResourceLocation, WornSlot> SLOTS = new ConcurrentSkipListMap<>();

	private CreatureWornSlots() {}

	/** One kind of slot. It holds one item. Everything that takes a creature is asked on the server only. */
	public interface WornSlot {
		/** Whether this creature has the slot now; the panel closes when one it shows is gone. */
		boolean has(Mob creature);

		/** Whether this item goes in at all, by the item alone: also asked on the client. */
		boolean fits(ItemStack stack);

		/** What the empty slot shows: a sprite of the block atlas, as {@code minecraft:item/empty_armor_slot_chestplate}. */
		ResourceLocation icon();

		/** What the empty slot is for: its tooltip. */
		Component name();

		/** What the creature wears in it now, empty for nothing; the core copies it before it moves it. */
		ItemStack get(Mob creature);

		/** Whether this player may put an item in now, also in exchange for the one worn. */
		boolean mayPut(ServerPlayer player, Mob creature);

		boolean mayTake(ServerPlayer player, Mob creature);

		/**
		 * After {@link #mayPut} or {@link #mayTake}: the creature wears {@code stack} from now on, a stack of its own of one
		 * item, or nothing when it is empty. What it wore before goes to the player: do not drop or give it here.
		 */
		void set(ServerPlayer player, Mob creature, ItemStack stack);
	}

	/** Both sides, in the mod constructor. An id is registered once. */
	public static void register(ResourceLocation id, WornSlot slot) {
		if (SLOTS.putIfAbsent(Objects.requireNonNull(id, "id"), Objects.requireNonNull(slot, "slot")) != null) {
			throw new IllegalStateException("Duplicate creature worn slot: " + id);
		}
	}

	/** The slot registered under this id, or null. */
	@Nullable
	public static WornSlot get(ResourceLocation id) {
		return SLOTS.get(id);
	}

	/** On the server: the slots this creature has now, at most {@link #MAX_SHOWN}. */
	public static List<ResourceLocation> of(Mob creature) {
		return SLOTS.entrySet().stream().filter(slot -> slot.getValue().has(creature)).map(Map.Entry::getKey).limit(MAX_SHOWN)
				.toList();
	}
}
