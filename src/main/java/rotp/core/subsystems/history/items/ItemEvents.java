package rotp.core.subsystems.history.items;

import javax.annotation.Nullable;

import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.copy.Halves;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** What the {@link ItemWatcher} hears from the game: nothing while nobody needs it. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class ItemEvents {
	private ItemEvents() {}

	/** Null while nobody watches, and on a client. */
	@Nullable
	private static ItemWatcher watcherIn(@Nullable LevelAccessor level) {
		HistoryRuntime runtime = ItemWatcher.watching && level instanceof ServerLevel there
				? HistoryRuntime.of(there.getServer()) : null;
		return runtime != null ? runtime.items : null;
	}

	/** The same for a being whose coming and going counts. What a player or a Stand has is looked at in any case. */
	@Nullable
	private static ItemWatcher watcherOf(Entity being, @Nullable LevelAccessor level) {
		return being instanceof Player || being instanceof StandEntity ? null : watcherIn(level);
	}

	// ---- what comes and goes

	// last, so that one another mod turns away is not heard of
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onJoin(EntityJoinLevelEvent event) {
		ItemWatcher items = watcherOf(event.getEntity(), event.getLevel());
		if (items != null) {
			items.joined(event.getEntity(), event.loadedFromDisk());
		}
	}

	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		Entity entity = event.getEntity();
		Entity.RemovalReason reason = entity.getRemovalReason();
		ItemWatcher items = watcherOf(entity, event.getLevel());
		// without a reason it only went out of view
		if (items == null || reason == null) {
			return;
		}
		if (reason.shouldDestroy()) {
			items.ended(entity);
		}
		else if (reason != Entity.RemovalReason.UNLOADED_TO_CHUNK) {
			items.wentAway(entity);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDrops(LivingDropsEvent event) {
		ItemWatcher items = watcherOf(event.getEntity(), event.getEntity().level());
		if (items != null) {
			items.dropped(event.getEntity(), event.getDrops());
		}
	}

	// A partial pickup can leave the stack on the ground without a Post event.
	@SubscribeEvent
	public static void beforePickup(ItemEntityPickupEvent.Pre event) {
		var item = event.getItemEntity();
		ItemWatcher items = watcherIn(item.level());
		if (items != null && !item.hasPickUpDelay()) {
			items.pickedUp(item, item.getItem().copy());
		}
	}

	@SubscribeEvent
	public static void onPickup(ItemEntityPickupEvent.Post event) {
		ItemWatcher items = watcherIn(event.getItemEntity().level());
		if (items != null) {
			items.pickedUp(event.getItemEntity(), event.getOriginalStack());
		}
	}

	// ---- what players reach into

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
		ItemWatcher items = watcherIn(event.getEntity().level());
		if (items != null && items.moves.notesOrigins() && event.getEntity() instanceof ServerPlayer player) {
			items.crafted(player, event.getInventory(), event.getCrafting());
		}
	}

	// first, before anybody changes what is there
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
		ItemWatcher items = watcherIn(event.getLevel());
		if (items != null && event.getEntity() instanceof ServerPlayer player) {
			items.used(player, player.serverLevel(), event.getPos());
		}
	}

	/** Fate opens no menu. The player can be in another level now, and either half of a chest can change. */
	public static void replayingBlockUse(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		ItemWatcher items = watcherIn(level);
		if (items == null) return;
		items.used(player, level, pos);
		if (state.getBlock() instanceof ChestBlock) {
			BlockPos other = Halves.other(pos, state);
			if (other != null && level.isLoaded(other)) items.used(player, level, other);
		}
	}

	// last, so that one another mod forbids is not heard of
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onBreak(BlockEvent.BreakEvent event) {
		ItemWatcher items = event.getState().hasBlockEntity() ? watcherIn(event.getLevel()) : null;
		if (items != null && event.getPlayer() instanceof ServerPlayer player) {
			items.used(player, player.serverLevel(), event.getPos());
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
		used(event.getEntity(), event.getTarget());
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onUseEntityAt(PlayerInteractEvent.EntityInteractSpecific event) {
		used(event.getEntity(), event.getTarget());
	}

	private static void used(Player user, Entity being) {
		ItemWatcher items = watcherOf(being, being.level());
		if (items != null && user instanceof ServerPlayer player) {
			items.used(player, being);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onPlace(BlockEvent.EntityPlaceEvent event) {
		ItemWatcher items = watcherIn(event.getLevel());
		if (items != null) {
			items.placed(event.getEntity(), (ServerLevel) event.getLevel(), event.getPos());
		}
	}

	@SubscribeEvent
	public static void onOpen(PlayerContainerEvent.Open event) {
		ItemWatcher items = watcherIn(event.getEntity().level());
		if (items != null && event.getEntity() instanceof ServerPlayer player) {
			items.opened(player, event.getContainer());
		}
	}

	@SubscribeEvent
	public static void onClose(PlayerContainerEvent.Close event) {
		ItemWatcher items = watcherIn(event.getEntity().level());
		if (items != null) {
			items.closed(event.getContainer());
		}
	}

	// ---- what happens to the watch itself

	/** Somebody turned the world back, whoever it was: things moved without anybody's doing. */
	@SubscribeEvent
	public static void onRewind(RewindAppliedEvent event) {
		ItemWatcher items = watcherIn(event.getLevel());
		if (items != null) {
			items.turnedBack(event);
		}
	}

	// first of all: what went from one to another until now was given
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void beforeOthersUndo(ZeroingStartEvent event) {
		ItemWatcher items = watcherIn(event.getLevel());
		if (items != null) {
			items.look();
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void afterOthersUndid(ZeroingStartEvent event) {
		ItemWatcher items = watcherIn(event.getLevel());
		if (items != null) {
			items.undone();
		}
	}

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		ItemWatcher items = watcherIn(event.getEntity().level());
		if (items != null && event.getEntity() instanceof ServerPlayer player) {
			items.left(player);
		}
	}
}
