package rotp.core.subsystems.history.items;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch.Kind;
import rotp.core.subsystems.history.apply.BlockWork;
import rotp.core.subsystems.history.apply.EntityWork;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.StackForms;
import rotp.core.subsystems.history.items.MoveList.Entry;
import rotp.core.subsystems.history.items.MoveList.How;
import rotp.core.subsystems.history.items.MoveList.Move;
import rotp.core.subsystems.history.items.MoveList.Side;

/**
 * Before the first surviving mark there is no machine watch. At an older rewind, use its actual inverse and
 * the inventories it put back. Subtract the known transfers first. Only opposite changes of the same stack on
 * a machine path can then be a return. Nothing is retained from this calculation except the matched moves.
 */
public final class MachineReturns {
	private final MinecraftServer server;
	private final Map<Side, Map<ItemForm, Long>> change = new LinkedHashMap<>();
	private final Map<GlobalPos, BlockState> previous = new HashMap<>();
	private final Map<GlobalPos, List<Side>> occupants = new HashMap<>();
	private final Map<Side, Set<GlobalPos>> cells = new HashMap<>();

	public MachineReturns(MinecraftServer server, MoveList moves, List<BlockWork.Undo> blocks,
			List<BlockWork.BlockEntityUndo> inventories, EntityWork.Plan entities) {
		this.server = server;
		for (BlockWork.Undo block : blocks) {
			if (!block.previous().hasBlockEntity() && !block.chunk().getBlockState(block.pos()).hasBlockEntity()) continue;
			previous.put(GlobalPos.of(block.level().dimension(), block.pos()), block.previous());
			block(moves, block.level(), block.chunk(), block.pos(), block.previousBlockEntity());
		}
		for (BlockWork.BlockEntityUndo inventory : inventories) {
			if (!previous.containsKey(GlobalPos.of(inventory.level().dimension(), inventory.pos()))) {
				block(moves, inventory.level(), inventory.chunk(), inventory.pos(), inventory.previous());
			}
		}
		for (EntityWork.Removal removed : entities.removals) entity(removed.entity().getUUID(), removed.before(), 1);
		for (EntityWork.Creation made : entities.creations) {
			if (!entities.notTaken.containsKey(made.uuid())) entity(made.uuid(), made.image(), -1);
		}
		for (EntityWork.Return back : entities.returns) {
			if (entities.notTaken.containsKey(back.uuid())) continue;
			entity(back.uuid(), back.before(), 1);
			entity(back.uuid(), back.image(), -1);
		}
	}

	private void block(MoveList moves, ServerLevel level, LevelChunk chunk, BlockPos pos, @Nullable CompoundTag before) {
		Side side = moves.sideOf(ItemWatcher.place(level, pos));
		// The unchanged half may be the only one touching the hopper.
		BlockPos other = Halves.other(pos, chunk.getBlockState(pos));
		if (other != null) {
			cells.put(side, Set.of(GlobalPos.of(level.dimension(), pos), GlobalPos.of(level.dimension(), other)));
		}
		if (before != null) BlockCopies.forEachStack(before, count(side, 1));
		CompoundTag after = BlockCopies.take(chunk, pos);
		if (after != null) BlockCopies.forEachStack(after, count(side, -1));
	}

	private void entity(UUID id, @Nullable EntityImage image, int sign) {
		if (image == null) return;
		CompoundTag saved = image.data().decode();
		EntityType<?> type = EntityType.by(saved).orElse(null);
		if (type == null || type != EntityType.ITEM && !saved.contains("Items")) return;
		var position = EntityCopies.positionOf(saved);
		if (position == null) return;
		Side side = new Side(type == EntityType.ITEM ? Kind.ITEM : Kind.BEING, id,
				GlobalPos.of(image.dimension(), BlockPos.containing(position)));
		EntityCopies.forEachStack(saved, count(side, sign));
		// A cart can overhang the block beside the one its centre is in.
		AABB bounds = type.getDimensions().makeBoundingBox(position.x, position.y, position.z);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
				BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))) {
			GlobalPos cell = GlobalPos.of(image.dimension(), pos.immutable());
			cells.computeIfAbsent(side, ignored -> new HashSet<>()).add(cell);
		}
	}

	private ObjIntConsumer<CompoundTag> count(Side side, int sign) {
		return (stack, size) -> StackForms.forEach(stack, size, server.registryAccess(),
				(form, amount) -> HeldItems.add(change.computeIfAbsent(side, ignored -> new HashMap<>()), form, sign * amount));
	}

	List<Entry> reversed(List<Entry> known, long now) {
		for (Entry entry : known) {
			if (!(entry instanceof Move move)) continue;
			// A loose stack disappearing used to name only its own cell, not the machine underneath it.
			if (move.from().kind() == Kind.ITEM && move.to().kind() == Kind.PLACE && move.how() == How.TRANSFER
					&& move.from().at().equals(move.to().at())) continue;
			discount(move.from(), move.form(), move.count());
			discount(move.to(), move.form(), -move.count());
		}
		change.forEach((holder, stock) -> {
			if (stock.isEmpty()) return;
			for (GlobalPos at : cells.getOrDefault(holder, Set.of(holder.at()))) {
				occupants.computeIfAbsent(at, ignored -> new ArrayList<>()).add(holder);
			}
		});
		List<Entry> result = new ArrayList<>();
		change.forEach((source, stock) -> {
			if (stock.values().stream().noneMatch(n -> n < 0)) return;
			Set<GlobalPos> seen = new HashSet<>();
			ArrayDeque<GlobalPos> path = new ArrayDeque<>();
			for (GlobalPos at : cells.getOrDefault(source, Set.of(source.at()))) outlets(at, path);
			while (!path.isEmpty() && stock.values().stream().anyMatch(n -> n < 0)) {
				GlobalPos at = path.removeFirst();
				if (!seen.add(at)) continue;
				for (Side receiver : occupants.getOrDefault(at, List.of())) {
					Map<ItemForm, Long> there = change.get(receiver);
					stock.replaceAll((form, balance) -> {
						long moved = Math.min(-balance, there.getOrDefault(form, 0L));
						if (moved <= 0) return balance;
						HeldItems.add(there, form, -moved);
						result.add(new Move(receiver, source, form, moved, now, How.REWIND));
						return balance + moved;
					});
				}
				outlets(at, path);
			}
		});
		return result;
	}

	private void discount(Side side, ItemForm form, long amount) {
		if (change.containsKey(side)) HeldItems.add(change.get(side), form, amount);
	}

	private void outlets(GlobalPos at, ArrayDeque<GlobalPos> path) {
		ServerLevel level = server.getLevel(at.dimension());
		BlockPos pos = at.pos();
		if (level == null || !level.isLoaded(pos)) return;
		BlockState state = previous.getOrDefault(at, level.getBlockState(pos));
		if (state.is(Blocks.HOPPER)) path.add(GlobalPos.of(at.dimension(), pos.relative(state.getValue(HopperBlock.FACING))));
		if (state.is(Blocks.DROPPER)) path.add(GlobalPos.of(at.dimension(), pos.relative(state.getValue(DispenserBlock.FACING))));
		if (state.is(Blocks.CRAFTER)) {
			path.add(GlobalPos.of(at.dimension(), pos.relative(state.getValue(BlockStateProperties.ORIENTATION).front())));
		}
		GlobalPos below = GlobalPos.of(at.dimension(), pos.below());
		if (previous.getOrDefault(below, level.getBlockState(below.pos())).is(Blocks.HOPPER)) path.add(below);
	}
}
