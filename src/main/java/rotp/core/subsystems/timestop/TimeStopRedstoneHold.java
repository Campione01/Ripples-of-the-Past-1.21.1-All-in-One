package rotp.core.subsystems.timestop;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mixin.timestop.ServerLevelBlockEventsInvoker;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Chunk-owned updates, indexed only while loaded. A receiver that loses its support still breaks immediately.
 * Vanilla queues piston events. Move those events with the chunk when the level drops it during a stop.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class TimeStopRedstoneHold {
	private final ServerLevel level;
	private final Map<Long, Pending> loaded = new HashMap<>();
	private long sequence;

	TimeStopRedstoneHold(ServerLevel level) {
		this.level = level;
	}

	boolean hold(BlockState receiver, BlockPos pos, Block source, BlockPos sourcePos, boolean movedByPiston) {
		if (!waits(receiver, pos, source)) return false;
		LevelChunk chunk = level.getChunkAt(pos);
		Pending pending = loaded.computeIfAbsent(chunk.getPos().toLong(),
				key -> chunk.getData(ModDataAttachmentTypes.STOPPED_UPDATES.get()));
		HeldUpdate update = new HeldUpdate(pos.immutable(), source, sourcePos.immutable(), movedByPiston);
		if (pending.updates.putIfAbsent(update, sequence++) == null) chunk.setUnsaved(true);
		return true;
	}

	/**
	 * Air and water have nothing to wait for. A component that lost its support comes off now, as breaking under it
	 * must show. A command block keeps running, as 1.16's did. The rest waits if it reacts to redstone, or if the
	 * change is a signal's: a modded component reacts to that one too, and a block that does not has no use for it.
	 */
	private boolean waits(BlockState receiver, BlockPos pos, Block source) {
		Block block = receiver.getBlock();
		if (receiver.isAir() || block instanceof LiquidBlock || block instanceof CommandBlock) {
			return false;
		}
		return (reactsToRedstone(block) || source.defaultBlockState().isSignalSource()) && receiver.canSurvive(level, pos);
	}

	private static boolean reactsToRedstone(Block block) {
		return block instanceof RedStoneWireBlock || block instanceof DiodeBlock || block instanceof RedstoneTorchBlock
				|| block instanceof RedstoneLampBlock || block instanceof DoorBlock || block instanceof TrapDoorBlock
				|| block instanceof FenceGateBlock || block instanceof PistonBaseBlock || block instanceof DispenserBlock
				|| block instanceof TntBlock || block instanceof NoteBlock || block instanceof BaseRailBlock
				|| block instanceof HopperBlock || block instanceof BellBlock || block instanceof CopperBulbBlock
				|| block instanceof CrafterBlock;
	}

	private List<Map.Entry<HeldUpdate, Long>> ordered(boolean readyOnly) {
		List<Map.Entry<HeldUpdate, Long>> result = new ArrayList<>();
		loaded.forEach((key, pending) -> {
			if (!readyOnly || !TimeFlowFields.isStill(level, new ChunkPos(key))
					&& !level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(new ChunkPos(key))) {
				result.addAll(pending.updates.entrySet());
			}
		});
		result.sort(Comparator.comparingLong(Map.Entry::getValue));
		return result;
	}

	void drain() {
		if (loaded.isEmpty()) return;
		TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		for (var entry : ordered(true)) {
			HeldUpdate update = entry.getKey();
			ChunkPos pos = new ChunkPos(update.pos());
			Pending pending = loaded.get(pos.toLong());
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
			if (chunk == null) continue;
			// A previous receiver can start a new stop or unload another receiver.
			if (pending == null || state.isTimeStopped(pos) || TimeFlowFields.isStill(level, pos) || !pending.updates.remove(update, entry.getValue())) continue;
			if (pending.updates.isEmpty()) loaded.remove(pos.toLong());
			chunk.setUnsaved(true);
			level.neighborChanged(chunk.getBlockState(update.pos()), update.pos(), update.source(), update.sourcePos(),
					update.movedByPiston());
		}
	}

	List<BlockPos> heldPositions() {
		return ordered(false).stream().map(entry -> entry.getKey().pos()).toList();
	}

	@SubscribeEvent
	public static void loaded(ChunkEvent.Load event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
		TimeStopScheduledTickHold.clock((LevelChunkTicks<Block>) chunk.getBlockTicks())
				.bind(level, chunk, LevelTimeRates.Channel.BLOCK_TICKS);
		TimeStopScheduledTickHold.clock((LevelChunkTicks<Fluid>) chunk.getFluidTicks())
				.bind(level, chunk, LevelTimeRates.Channel.FLUID_TICKS);
		reindex(level, chunk);
	}

	/** Replacing saved attachments in a history transaction also replaces the queue object. */
	public static void reindex(ServerLevel level, LevelChunk chunk) {
		if (level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
			level.getData(ModDataAttachmentTypes.TIME_STOP.get()).redstoneHold.loaded.remove(chunk.getPos().toLong());
		}
		if (!chunk.hasData(ModDataAttachmentTypes.STOPPED_UPDATES.get())) return;
		Pending pending = chunk.getData(ModDataAttachmentTypes.STOPPED_UPDATES.get());
		if (!pending.updates.isEmpty()) {
			TimeStopRedstoneHold hold = level.getData(ModDataAttachmentTypes.TIME_STOP.get()).redstoneHold;
			hold.loaded.put(chunk.getPos().toLong(), pending);
			for (long order : pending.updates.values()) hold.sequence = Math.max(hold.sequence, order + 1);
		}
		if (!pending.events.isEmpty()) {
			((ServerLevelBlockEventsInvoker) level).jojo_ripples$blockEvents().addAll(pending.events);
			pending.events.clear();
			chunk.setUnsaved(true);
		}
	}

	@SubscribeEvent
	public static void unloaded(ChunkEvent.Unload event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
		TimeStopState state = level.getExistingDataOrNull(ModDataAttachmentTypes.TIME_STOP.get());
		if (state != null) state.redstoneHold.loaded.remove(chunk.getPos().toLong());
		if (TimeFlowFields.isStill(level, chunk.getPos()) || state != null && state.isTimeStopped(chunk.getPos())) {
			var events = ((ServerLevelBlockEventsInvoker) level).jojo_ripples$blockEvents();
			events.removeIf(blockEvent -> {
				if (ChunkPos.asLong(blockEvent.pos()) != chunk.getPos().toLong()) return false;
				chunk.getData(ModDataAttachmentTypes.STOPPED_UPDATES.get()).events.add(blockEvent);
				chunk.setUnsaved(true);
				return true;
			});
		}
	}

	private record HeldUpdate(BlockPos pos, Block source, BlockPos sourcePos, boolean movedByPiston) {}

	public static final class Pending implements INBTSerializable<ListTag> {
		private final Map<HeldUpdate, Long> updates = new LinkedHashMap<>();
		private final List<BlockEventData> events = new ArrayList<>();

		@Override
		public ListTag serializeNBT(HolderLookup.Provider registries) {
			ListTag rows = new ListTag();
			updates.forEach((update, order) -> {
				CompoundTag row = row(update.pos(), update.source());
				row.putLong("source", update.sourcePos().asLong());
				row.putBoolean("piston", update.movedByPiston());
				row.putLong("order", order);
				rows.add(row);
			});
			for (BlockEventData event : events) {
				CompoundTag row = row(event.pos(), event.block());
				row.putInt("a", event.paramA());
				row.putInt("b", event.paramB());
				rows.add(row);
			}
			return rows;
		}

		private static CompoundTag row(BlockPos pos, Block block) {
			CompoundTag row = new CompoundTag();
			row.putLong("pos", pos.asLong());
			row.putString("block", BuiltInRegistries.BLOCK.getKey(block).toString());
			return row;
		}

		@Override
		public void deserializeNBT(HolderLookup.Provider registries, ListTag rows) {
			for (Tag tag : rows) {
				CompoundTag row = (CompoundTag) tag;
				BlockPos pos = BlockPos.of(row.getLong("pos"));
				Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(row.getString("block")));
				if (row.contains("source")) {
					updates.put(new HeldUpdate(pos, block, BlockPos.of(row.getLong("source")), row.getBoolean("piston")),
							row.getLong("order"));
				}
				else {
					events.add(new BlockEventData(pos, block, row.getInt("a"), row.getInt("b")));
				}
			}
		}
	}
}
