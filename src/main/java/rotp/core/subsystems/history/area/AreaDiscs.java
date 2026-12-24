package rotp.core.subsystems.history.area;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.image.EntityImage;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

/**
 * The record of the discs that keep somebody's Stand follows a place that goes back to a moment: the Stand of a disc that
 * is gone with it is free again, and that of a disc that is back is taken.
 */
final class AreaDiscs {
	private final MinecraftServer server;
	/** The Stand on each disc by the disc's id: what the place holds of them before the write, and after it. */
	private final Map<UUID, ResourceLocation> before = new HashMap<>();
	private final Map<UUID, ResourceLocation> after = new HashMap<>();
	private final Map<UUID, ResourceLocation> takenOff = new HashMap<>();
	private final Map<UUID, ResourceLocation> entered = new HashMap<>();

	AreaDiscs(MinecraftServer server, AreaChange change) {
		this.server = server;
		HolderLookup.Provider registries = server.registryAccess();
		AreaDelta delta = change.delta();
		delta.dataBefore().values().forEach(saved -> before.putAll(SingleStacks.discs(saved, registries)));
		delta.dataAfter().values().forEach(saved -> after.putAll(SingleStacks.discs(saved, registries)));
		change.fills().forEach(fill -> fill.noRoom().forEach(stack -> after.putAll(discs(stack, registries))));
		delta.beingsBefore().values().forEach(image -> before.putAll(discs(image, registries)));
		delta.beingsAfter().values().forEach(image -> after.putAll(discs(image, registries)));
		for (AreaChange.PlayerChange player : change.players()) {
			before.putAll(discs(player.before(), registries));
			after.putAll(discs(player.after(), registries));
		}
		for (AreaGifts.Gift gift : change.handout().stacks()) {
			after.putAll(discs(gift.stack(), registries));
		}
	}

	private static Map<UUID, ResourceLocation> discs(ItemStack stack, HolderLookup.Provider registries) {
		CompoundTag holder = new CompoundTag();
		holder.put("stack", stack.save(registries));
		return SingleStacks.discs(holder, registries);
	}

	private static Map<UUID, ResourceLocation> discs(EntityImage image, HolderLookup.Provider registries) {
		return SingleStacks.discs(image.data().decode(), registries);
	}

	void move() {
		StandHolders record = StandHolders.get(server);
		before.forEach((disc, stand) -> {
			if (!after.containsKey(disc) && record.takeFromDisc(disc, stand)) {
				takenOff.put(disc, stand);
			}
		});
		after.forEach((disc, stand) -> {
			if (!before.containsKey(disc) && !record.isOnRecord(disc)) {
				record.putOnDisc(disc, stand);
				entered.put(disc, stand);
			}
		});
	}

	void undo() {
		StandHolders record = StandHolders.get(server);
		entered.forEach(record::takeFromDisc);
		entered.clear();
		takenOff.forEach(record::putOnDisc);
		takenOff.clear();
	}

	boolean hasMoved() {
		return !takenOff.isEmpty() || !entered.isEmpty();
	}
}
