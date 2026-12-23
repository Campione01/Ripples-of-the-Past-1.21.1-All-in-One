package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import rotp.core.subsystems.history.apply.Recovery;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** What players are handed as a part of a write: into their bag, and at their feet what finds no room there. */
final class AreaGifts {
	record Gift(UUID player, ItemStack stack) {}

	private final MinecraftServer server;
	private final List<Gift> gifts;
	private final Map<UUID, List<ItemStack>> bagsBefore = new LinkedHashMap<>();
	private final List<ItemEntity> atFeet = new ArrayList<>();

	AreaGifts(MinecraftServer server, List<Gift> gifts) {
		this.server = server;
		this.gifts = gifts;
	}

	/** Throws if something can be handed to nobody. */
	void hand() {
		for (Gift gift : gifts) {
			ServerPlayer player = player(gift.player());
			ItemStack rest = gift.stack().copy();
			// the bag of somebody on the death screen is thrown away when they get up
			if (player.isAlive()) {
				bagsBefore.computeIfAbsent(player.getUUID(), uuid -> copyOf(player.getInventory()));
				player.getInventory().add(rest);
			}
			while (!rest.isEmpty()) {
				layDown(player, rest.split(rest.getMaxStackSize()));
			}
		}
	}

	private static List<ItemStack> copyOf(Inventory bag) {
		List<ItemStack> copy = new ArrayList<>(bag.getContainerSize());
		for (int slot = 0; slot < bag.getContainerSize(); slot++) {
			copy.add(bag.getItem(slot).copy());
		}
		return copy;
	}

	private void layDown(ServerPlayer player, ItemStack stack) {
		ItemEntity item = new ItemEntity(player.serverLevel(), player.getX(), player.getY(), player.getZ(), stack, 0.0, 0.0, 0.0);
		item.setDefaultPickUpDelay();
		atFeet.add(item);
		if (!player.serverLevel().addFreshEntity(item)) {
			throw new IllegalStateException("Could not lay " + stack + " at the feet of " + player.getUUID());
		}
	}

	private ServerPlayer player(UUID uuid) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player == null) {
			throw new IllegalStateException("No player online with the id " + uuid);
		}
		return player;
	}

	void undo() {
		Recovery recovery = new Recovery();
		for (ItemEntity item : atFeet) {
			recovery.attempt(item::discard);
		}
		atFeet.clear();
		bagsBefore.forEach((uuid, before) -> recovery.attempt(() -> {
			Inventory bag = player(uuid).getInventory();
			for (int slot = 0; slot < before.size(); slot++) {
				bag.setItem(slot, before.get(slot));
			}
		}));
		bagsBefore.clear();
		recovery.throwIfFailed();
	}

	/** Whose bag is no longer what it was. */
	Set<UUID> players() {
		return bagsBefore.keySet();
	}
}
