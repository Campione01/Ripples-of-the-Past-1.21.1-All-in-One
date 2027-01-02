package rotp.core.subsystems.history;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.fate.FateRuntime;
import rotp.core.subsystems.history.apply.PlayerWork;
import rotp.core.subsystems.history.area.AreaRuntime;
import rotp.core.subsystems.history.area.NotedBeings;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.copy.ReloadProof;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.pending.PendingWork;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What the world-history service hears from the game. Chunk and entity handlers check whether history needs them
 * before looking up sessions or pending work.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class HistoryEvents {
	private HistoryEvents() {}

	@SubscribeEvent
	public static void onServerAboutToStart(ServerAboutToStartEvent event) {
		HistoryRuntime.serverStarting(event.getServer());
	}

	@SubscribeEvent
	public static void onServerStarted(ServerStartedEvent event) {
		HistoryRuntime runtime = HistoryRuntime.current();
		if (runtime != null && runtime.server == event.getServer()) {
			runtime.areas.start();
		}
	}

	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent event) {
		HistoryRuntime runtime = HistoryRuntime.current();
		if (runtime != null && runtime.server == event.getServer()) {
			runtime.serverStopping();
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		HistoryRuntime.serverStopped(event.getServer());
	}

	@SubscribeEvent
	public static void onTagsUpdated(TagsUpdatedEvent event) {
		if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
			// a data pack rule may trust a type now, or no longer
			ReloadProof.clear();
		}
	}

	// last: the tick is over for every other listener too
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onServerTickEnd(ServerTickEvent.Post event) {
		// the fate ledgers first: a node due this tick comes due before this tick's rewinds
		FateRuntime fate = FateRuntime.current();
		if (fate != null && fate.server == event.getServer() && (FateRuntime.recording || FateRuntime.running)) {
			fate.tickEnd();
		}
		HistoryRuntime runtime = HistoryRuntime.current();
		if (runtime != null && runtime.server == event.getServer()) {
			runtime.tickEnd();
		}
	}

	@SubscribeEvent
	public static void onLevelLoad(LevelEvent.Load event) {
		if (event.getLevel() instanceof ServerLevel level) {
			PendingWork.levelLoaded(level);
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime != null) {
				runtime.levelUnloaded(level);
			}
		}
	}

	@SubscribeEvent
	public static void onLevelSave(LevelEvent.Save event) {
		if (PendingStore.anyPlayer && event.getLevel() instanceof ServerLevel level
				&& level.dimension() == Level.OVERWORLD) {
			PendingWork.worldSaved(level.getServer());
		}
	}

	@SubscribeEvent
	public static void onChunkLoad(ChunkEvent.Load event) {
		if (!(PendingStore.anyPatch || HistoryRuntime.anySession)
				|| !(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) {
			return;
		}
		HistoryRuntime runtime = runtimeOf(level);
		// The patch first: a session that samples the chunk has to see it as the rewind left it. While the server stops no
		// tick comes that could finish a patch, so the chunk goes on waiting for it.
		if (PendingStore.anyPatch && runtime != null && level.getServer().isRunning()) {
			if (HistoryRuntime.anySession) runtime.beforePatch(level, chunk);
			PendingWork.chunkLoaded(level, chunk, runtime::journalOf, runtime::finishThisTick);
		}
		if (runtime != null && HistoryRuntime.anySession) {
			runtime.chunkLoaded(level, chunk);
		}
	}

	@SubscribeEvent
	public static void onChunkUnload(ChunkEvent.Unload event) {
		if (HistoryRuntime.anySession && event.getLevel() instanceof ServerLevel level
				&& event.getChunk() instanceof LevelChunk chunk) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime != null) {
				runtime.chunkUnloaded(level, chunk);
			}
		}
	}

	@SubscribeEvent
	public static void onChunkWatched(ChunkWatchEvent.Watch event) {
		if (HistoryRuntime.anyNearPlayers) {
			HistoryRuntime runtime = runtimeOf(event.getLevel());
			if (runtime != null) {
				runtime.chunkWatched(event.getLevel(), event.getPos().toLong());
			}
		}
	}

	@SubscribeEvent
	public static void onChunkSave(ChunkDataEvent.Save event) {
		if (!(PendingStore.anyPatch || AreaRuntime.anyUnsaved()) || !(event.getLevel() instanceof ServerLevel level)) {
			return;
		}
		if (PendingStore.anyPatch) {
			PendingWork.chunkSaved(level, event.getChunk());
		}
		HistoryRuntime runtime = AreaRuntime.anyUnsaved() ? runtimeOf(level) : null;
		if (runtime != null) {
			runtime.areas.chunkSaved(level, event.getChunk().getPos());
		}
	}

	// first: an entity this stops is one no other listener should meet
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onEntityJoining(EntityJoinLevelEvent event) {
		if (!(PendingStore.anyTombstone || HistoryRuntime.guardingJoins)
				|| !(event.getLevel() instanceof ServerLevel level)) {
			return;
		}
		Entity entity = event.getEntity();
		if (entity instanceof Player) {
			return;
		}
		if (PendingStore.anyTombstone && event.loadedFromDisk() && PendingWork.isStaleCopy(level.getServer(), entity)) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime != null && HistoryRuntime.anySession) runtime.staleCopy(entity);
			event.setCanceled(true);
			// so that what rode it or what it rode does not wait for it
			entity.setRemoved(Entity.RemovalReason.DISCARDED);
			return;
		}
		if (HistoryRuntime.guardingJoins) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime != null && runtime.stopsJoin(entity, event.loadedFromDisk())) {
				event.setCanceled(true);
			}
		}
	}

	// last, and not for a join another listener stopped
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onEntityJoined(EntityJoinLevelEvent event) {
		if ((HistoryRuntime.anySession || NotedBeings.any() || AreaRuntime.remembering())
				&& event.getLevel() instanceof ServerLevel level) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime == null) {
				return;
			}
			if (HistoryRuntime.anySession) {
				runtime.entityJoined(event.getEntity(), event.loadedFromDisk());
			}
			if (NotedBeings.any()) {
				NotedBeings.joined(runtime.server, event.getEntity());
			}
			if (AreaRuntime.remembering()) {
				runtime.areas.entityJoined(event.getEntity(), event.loadedFromDisk());
			}
		}
	}

	@SubscribeEvent
	public static void onEntityLeft(EntityLeaveLevelEvent event) {
		if ((HistoryRuntime.anySession || NotedBeings.any() || AreaRuntime.remembering())
				&& event.getLevel() instanceof ServerLevel level) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime == null) {
				return;
			}
			if (HistoryRuntime.anySession) {
				runtime.entityLeft(event.getEntity());
			}
			if (NotedBeings.any()) {
				NotedBeings.left(runtime.server, event.getEntity(), runtime.isOwnWork(event.getEntity()));
			}
			if (AreaRuntime.remembering()) {
				runtime.areas.entityLeft(event.getEntity());
			}
		}
	}

	@SubscribeEvent
	public static void onSectionEntered(EntityEvent.EnteringSection event) {
		if (HistoryRuntime.anySquare && event.didChunkChange() && event.getEntity().level() instanceof ServerLevel level) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime != null) {
				runtime.chunkEntered(event.getEntity());
			}
		}
	}

	@SubscribeEvent
	public static void onTurned(CreatureTurnedEvent event) {
		if ((HistoryRuntime.anySession || NotedBeings.any() || AreaRuntime.remembering())
				&& event.getFrom().level() instanceof ServerLevel level) {
			HistoryRuntime runtime = runtimeOf(level);
			if (runtime == null) {
				return;
			}
			if (HistoryRuntime.anySession) {
				runtime.turned(event.getFrom(), event.getInto());
			}
			runtime.areas.turnedInto(event.getFrom(), event.getInto());
		}
	}

	// last, like the ones after it: what no other listener has stopped or changed
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeathDrops(LivingDropsEvent event) {
		if (AreaRuntime.remembering() && event.getEntity().level() instanceof ServerLevel level) {
			dropped(level, event.getEntity(), event.getDrops());
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onTossed(ItemTossEvent event) {
		if (AreaRuntime.remembering() && event.getPlayer() instanceof ServerPlayer player) {
			dropped(player.serverLevel(), player, List.of(event.getEntity()));
		}
	}

	private static void dropped(ServerLevel level, Entity from, Collection<ItemEntity> items) {
		HistoryRuntime runtime = runtimeOf(level);
		if (runtime != null) {
			runtime.areas.dropped(from, items);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
		if (!AreaRuntime.remembering() || !(event.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		List<ItemStack> got = new ArrayList<>(List.of(event.getCrafting()));
		List<ItemStack> given = new ArrayList<>();
		for (int slot = 0; slot < event.getInventory().getContainerSize(); slot++) {
			ItemStack used = event.getInventory().getItem(slot);
			if (!used.isEmpty()) {
				given.add(used.copyWithCount(1));
				got.add(used.getCraftingRemainingItem());
			}
		}
		exchanged(player, got, given);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onTraded(TradeWithVillagerEvent event) {
		if (AreaRuntime.remembering() && event.getEntity() instanceof ServerPlayer player) {
			MerchantOffer offer = event.getMerchantOffer();
			exchanged(player, List.of(offer.getResult()), List.of(offer.getCostA(), offer.getCostB()));
		}
	}

	private static void exchanged(ServerPlayer player, List<ItemStack> got, List<ItemStack> given) {
		HistoryRuntime runtime = runtimeOf(player.serverLevel());
		if (runtime != null && !got.getFirst().isEmpty() && !given.isEmpty()) {
			runtime.areas.exchanged(player, copies(got), copies(given));
		}
	}

	private static List<ItemStack> copies(List<ItemStack> stacks) {
		return stacks.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onPlaced(BlockEvent.EntityPlaceEvent event) {
		if (!AreaRuntime.remembering() || !(event.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		ItemStack used = madeOf(player, event.getPlacedBlock().getBlock());
		HistoryRuntime runtime = used != null ? runtimeOf(player.serverLevel()) : null;
		if (runtime != null) {
			runtime.areas.placed(player, event instanceof BlockEvent.EntityMultiPlaceEvent several
					? partsOf(several.getReplacedBlockSnapshots()) : List.of(event.getPos()), used);
		}
	}

	/** Where the parts of a block stand; first that which carries its item. */
	private static List<BlockPos> partsOf(List<BlockSnapshot> snapshots) {
		return snapshots.stream().sorted(Comparator.comparing(part -> !Halves.carriesItem(part.getCurrentState())))
				.map(BlockSnapshot::getPos).toList();
	}

	/**
	 * What a player gives for a block they set; until the event is over they still have it in their hand. Null if they give
	 * nothing, or if it is a block that came of something else they did, as a tree grows or a field is hoed.
	 */
	@Nullable
	private static ItemStack madeOf(Player player, Block block) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);
			if (!held.isEmpty() && held.is(block.asItem())) {
				return player.hasInfiniteMaterials() ? null : held.copyWithCount(1);
			}
		}
		return null;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			HistoryRuntime runtime = HistoryRuntime.of(player.getServer());
			if (runtime != null) {
				if (HistoryRuntime.anySession || PendingStore.anyPlayer) {
					runtime.playerLoggedIn(player);
				}
				runtime.areas.playerLoggedIn(player);
			}
		}
	}

	@SubscribeEvent
	public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (HistoryRuntime.anySession && event.getEntity() instanceof ServerPlayer player) {
			HistoryRuntime runtime = HistoryRuntime.of(player.getServer());
			if (runtime != null) {
				runtime.playerLoggedOut(player);
			}
		}
	}

	@SubscribeEvent
	public static void onRewindApplied(RewindAppliedEvent event) {
		HistoryRuntime runtime = runtimeOf(event.getLevel());
		// a rewind of the whole world tells the area writes by itself
		if (runtime != null && !runtime.rewindingWorld()) {
			runtime.areas.rewoundElsewhere(event);
		}
	}

	// last: where a rewind sends a player is not for another listener to change
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onRespawnPosition(PlayerRespawnPositionEvent event) {
		HistoryRuntime runtime = HistoryRuntime.current();
		if (runtime != null && runtime.reloading != null) {
			PlayerWork.onRespawnPosition(runtime, event);
		}
	}

	// first: every other listener of the respawn has to find the player's rewound data
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
		HistoryRuntime runtime = HistoryRuntime.current();
		if (runtime != null && runtime.reloading != null) {
			PlayerWork.onRespawn(runtime, event);
		}
	}

	// a chunk event can come while the server stops (its last saves), when the public lookup already refuses
	private static HistoryRuntime runtimeOf(ServerLevel level) {
		HistoryRuntime runtime = HistoryRuntime.current();
		return runtime != null && runtime.server == level.getServer() && level.getServer().isSameThread() ? runtime : null;
	}
}
