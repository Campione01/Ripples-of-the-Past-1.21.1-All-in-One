package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import rotp.core.api.history.ItemForm;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.StackForms;
import rotp.core.subsystems.history.items.MoveList.Side;
import rotp.core.subsystems.history.pending.ChunkPatch;
import rotp.core.subsystems.history.pending.PendingStore;

/** What a rewind put outside a surviving square, followed to its present holder. Only a found stack is charged. */
public final class ReturnedItems {
	private record Slot(Supplier<ItemStack> read, Consumer<ItemStack> write, ItemStack before, ItemStack after) {}
	private record Spill(GlobalPos at, List<ItemStack> stacks) {}

	private final MinecraftServer server;
	private final Map<UUID, Entity> live;
	private final Predicate<Side> outside;
	private final MoveList moves;
	private final List<Slot> slots = new ArrayList<>();
	private final List<Spill> spills = new ArrayList<>();
	private final List<ItemEntity> empty = new ArrayList<>();
	private final Map<ServerLevel, Map<Long, ChunkPatch>> patches = new HashMap<>();
	private final Set<UUID> discs = new HashSet<>();
	private final List<MoveList.Entry> transfers = new ArrayList<>();
	private int written;

	public ReturnedItems(MinecraftServer server, Map<UUID, Entity> live, Predicate<Side> outside, MoveList moves) {
		this.server = server;
		this.live = live;
		this.outside = outside;
		this.moves = moves;
	}

	void clear() {
		slots.clear();
		spills.clear();
		empty.clear();
		patches.clear();
		discs.clear();
		transfers.clear();
	}

	void received(Side holder, ItemForm form, Settlement.Piece piece) {
		transfers.add(new MoveList.Move(holder, piece.from(), form, piece.count(),
				server.overworld().getGameTime(), MoveList.How.REWIND));
		if (!form.equals(piece.form())) {
			transfers.add(new MoveList.Change(piece.from(), form, piece.form(), piece.count()));
		}
	}

	List<MoveList.Entry> transfers() {
		return transfers;
	}

	/** The amounts left in wanted are settled by the ordinary rule for things carried away. */
	void find(Side holder, Map<ItemForm, Long> wanted) {
		if (!outside.test(holder)) return;
		if (holder.who() instanceof GlobalPos at) {
			find(at, wanted);
			GlobalPos other = moves.otherHalf(at);
			if (other != null && !wanted.isEmpty()) find(other, wanted);
		}
		else if (holder.who() instanceof UUID id) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			Entity being = player != null ? player : live.get(id);
			if (being == null) return;
			GlobalPos at = GlobalPos.of(being.level().dimension(), being.blockPosition());
			if (player != null) {
				find(player.getInventory(), at, wanted);
				find(player.getEnderChestInventory(), at, wanted);
				find(player.inventoryMenu.getCraftSlots(), at, wanted);
				find(player.containerMenu::getCarried, player.containerMenu::setCarried, at, wanted);
			}
			else if (being instanceof Container container) find(container, at, wanted);
			else if (being instanceof ItemEntity item && find(item::getItem, item::setItem, at, wanted)) empty.add(item);
		}
	}

	private void find(GlobalPos at, Map<ItemForm, Long> wanted) {
		ServerLevel level = server.getLevel(at.dimension());
		if (level == null) return;
		if (level.isLoaded(at.pos()) && level.getBlockEntity(at.pos()) instanceof Container container) {
			find(container, at, wanted);
		}
		else if (!level.isLoaded(at.pos())) {
			long pos = ChunkPos.asLong(at.pos());
			PendingStore store = PendingStore.existing(level);
			if (store == null || store.patch(pos) == null) return;
			Map<Long, ChunkPatch> changed = patches.computeIfAbsent(level, ignored -> new HashMap<>());
			ChunkPatch queued = changed.getOrDefault(pos, store.patch(pos));
			ChunkPatch left = queued.mapContents(at.pos(), saved -> {
				List<ItemStack> over = new ArrayList<>();
				CompoundTag after = StackForms.without(saved, BlockCopies::forEachStack, wanted, server.registryAccess(), over);
				if (after != saved) {
					Map<ItemForm, Long> held = new HashMap<>();
					BlockCopies.forEachStack(saved, (stack, size) -> StackForms.forEach(stack, size, server.registryAccess(),
							(form, count) -> HeldItems.add(held, form, count)));
					BlockCopies.forEachStack(after, (stack, size) -> StackForms.forEach(stack, size, server.registryAccess(),
							(form, count) -> HeldItems.add(held, form, -count)));
					charge(held, wanted, over, at);
				}
				return after;
			});
			if (queued != left) changed.put(pos, left);
		}
	}

	private void find(Container holder, GlobalPos at, Map<ItemForm, Long> wanted) {
		for (int index = 0; index < holder.getContainerSize() && !wanted.isEmpty(); index++) {
			int slot = index;
			find(() -> holder.getItem(slot), stack -> {
				holder.setItem(slot, stack);
				holder.setChanged();
			}, at, wanted);
		}
	}

	private boolean find(Supplier<ItemStack> read, Consumer<ItemStack> write, GlobalPos at, Map<ItemForm, Long> wanted) {
		ItemStack before = read.get();
		if (wanted.isEmpty() || before.isEmpty()) return false;
		Map<ItemForm, Long> held = HeldItems.counted(before, server.registryAccess());
		if (held.keySet().stream().noneMatch(wanted::containsKey)) return false;
		CompoundTag saved = new CompoundTag();
		saved.put("Item", before.save(server.registryAccess()));
		List<ItemStack> over = new ArrayList<>();
		CompoundTag left = StackForms.without(saved, BlockCopies::eachStack, wanted, server.registryAccess(), over);
		if (left == saved) return false;
		ItemStack after = ItemStack.parseOptional(server.registryAccess(), left.getCompound("Item"));
		ItemForm.forEach(after, server.registryAccess(), (form, count) -> HeldItems.add(held, form, -count));
		charge(held, wanted, over, at);
		slots.add(new Slot(read, write, before.copy(), after));
		return after.isEmpty();
	}

	private void charge(Map<ItemForm, Long> held, Map<ItemForm, Long> wanted, List<ItemStack> over, GlobalPos at) {
		for (ItemStack stack : over) {
			ItemForm.forEach(stack, server.registryAccess(), (form, count) -> HeldItems.add(held, form, -count));
		}
		held.forEach((form, count) -> {
			HeldItems.add(wanted, form, -count);
			UUID disc = StandDiscItem.discId(form.stack(1));
			if (disc != null) discs.add(disc);
		});
		if (!over.isEmpty()) spills.add(new Spill(at, over));
	}

	public boolean returnsDisc(UUID disc) {
		return discs.contains(disc);
	}

	public void prepare(java.util.function.Function<PendingStore, PendingStore.Publication> publication) {
		patches.forEach((level, changed) -> changed.forEach((pos, patch) ->
				publication.apply(PendingStore.of(level)).replace(pos, patch, null)));
	}

	public void apply() {
		for (Slot slot : slots) {
			if (!ItemStack.matches(slot.read().get(), slot.before())) {
				throw new IllegalStateException("The holder of a returned stack changed during the rewind");
			}
			written++;
			slot.write().accept(slot.after());
		}
	}

	public void undo(Consumer<Runnable> attempt) {
		while (written > 0) {
			Slot slot = slots.get(--written);
			attempt.accept(() -> slot.write().accept(slot.before()));
		}
	}

	public void finish() {
		empty.forEach(Entity::discard);
		for (Spill spill : spills) {
			Leftovers.lay(server.getLevel(spill.at().dimension()), spill.at().pos(), spill.stacks());
		}
	}
}
