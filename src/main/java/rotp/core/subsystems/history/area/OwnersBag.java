package rotp.core.subsystems.history.area;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.subsystems.history.area.NotUndone.Held;
import rotp.core.subsystems.history.image.SavedStack;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The bag of whoever made a write, while its undo is planned. What the write had handed them goes out of it again and
 * stands where it stood; what they have not got there any more stays away.
 */
final class OwnersBag {
	private final ServerLevel level;
	@Nullable private final ServerPlayer owner;
	/** How many of a form are not promised for anything yet. */
	private final Map<CompoundTag, Integer> left = new HashMap<>();
	private final Long2ObjectMap<Held> forBlocks = new Long2ObjectOpenHashMap<>();
	private final Map<UUID, Held> forBeings = new HashMap<>();

	/** @param owner null for nobody; somebody who is offline or dead gives nothing */
	OwnersBag(ServerLevel level, @Nullable UUID owner) {
		this.level = level;
		ServerPlayer player = owner != null ? level.getServer().getPlayerList().getPlayer(owner) : null;
		this.owner = player != null && player.isAlive() ? player : null;
	}

	/** Whether they still have what they were handed for this block, and it goes back there. */
	boolean givesFor(BlockPos pos, Held held) {
		boolean gives = gives(held);
		if (gives) {
			forBlocks.put(pos.asLong(), held);
		}
		return gives;
	}

	/** {@link #givesFor(BlockPos, Held)} for a creature or a thing. */
	boolean givesFor(UUID being, Held held) {
		boolean gives = gives(held);
		if (gives) {
			forBeings.put(being, held);
		}
		return gives;
	}

	private boolean gives(Held held) {
		if (owner == null || !owner.getUUID().equals(held.player())) {
			return false;
		}
		int has = left.computeIfAbsent(held.form(), form -> AreaGifts.count(owner.getInventory(), one(form)));
		if (has < held.count()) {
			return false;
		}
		left.put(held.form(), has - held.count());
		return true;
	}

	private ItemStack one(CompoundTag form) {
		return SavedStack.one(form, level.registryAccess());
	}

	/** What goes out of the bag in the end; not everything it was promised for has to be in the finished plan. */
	AreaGifts.Handout price(AreaDelta undo) {
		Map<CompoundTag, Integer> counts = new LinkedHashMap<>();
		CellSet cells = new CellSet(undo, level.getMinBuildHeight());
		forBlocks.forEach((pos, held) -> {
			if (cells.contains(BlockPos.getX(pos), BlockPos.getY(pos), BlockPos.getZ(pos))) {
				counts.merge(held.form(), held.count(), Integer::sum);
			}
		});
		forBeings.forEach((uuid, held) -> {
			if (undo.beingsAfter().containsKey(uuid)) {
				counts.merge(held.form(), held.count(), Integer::sum);
			}
		});
		List<AreaGifts.Gift> taken = counts.entrySet().stream()
				.map(price -> new AreaGifts.Gift(owner.getUUID(), one(price.getKey()).copyWithCount(price.getValue()))).toList();
		return new AreaGifts.Handout(taken, List.of(), Map.of());
	}
}
