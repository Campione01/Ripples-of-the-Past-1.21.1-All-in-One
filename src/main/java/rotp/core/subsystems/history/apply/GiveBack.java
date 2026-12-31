package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.items.ItemWatcher;
import rotp.core.subsystems.history.items.MachineReturns;
import rotp.core.subsystems.history.items.MoveList;
import rotp.core.subsystems.history.items.MoveList.Parted;
import rotp.core.subsystems.history.items.MoveList.Side;
import rotp.core.subsystems.history.items.Origins;
import rotp.core.subsystems.history.items.ReturnedItems;
import rotp.core.subsystems.history.session.EntityLedger;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/**
 * What those whom a whole-world rewind leaves as they are had parted with since the mark: put into a chest, thrown
 * down, set as a block, handed to somebody. All that goes back to the mark, where it was theirs, so they get it again:
 * into the bag or at their feet; who is away finds it where they had put it.
 */
final class GiveBack {
	private static final Logger LOGGER = LogUtils.getLogger();

	private final HistoryRuntime runtime;
	private final WholeWorldSessionImpl session;
	private final RewindRequest request;
	private final Set<UUID> playersLeft;
	private final Set<GlobalPos> placesLeft = new HashSet<>();
	@Nullable final Origins origins;
	@Nullable final ReturnedItems returned;
	private final Map<Object, Boolean> strangers = new HashMap<>();
	private MoveList.Cut cut;

	/** @param playersLeft those online who stay as they are, but not those who are as at the mark: they gave nothing */
	GiveBack(HistoryRuntime runtime, WholeWorldSessionImpl session, RewindRequest request, Rewinder rewinder,
			Set<UUID> playersLeft, Map<UUID, Entity> live, Set<UUID> named) {
		this.runtime = runtime;
		this.session = session;
		this.request = request;
		this.playersLeft = playersLeft;
		// asked before the apply: what a rule goes by may go back with the world
		boolean trace = request.nothingTwice() && session.ofSquare();
		MoveList moves = runtime.items.moves.forMark(session);
		Set<GlobalPos> places = moves.placesSince(session.movesAtMark(), trace);
		if (trace && request.respectsTimeImmunities()) {
			// A hopper can fill a protected inventory without any recorded interaction with that place.
			session.levels.forEach((dimension, image) -> image.chunks.values().forEach(chunk -> {
				for (long packed : chunk.blockEntities.keySet()) places.add(GlobalPos.of(dimension, BlockPos.of(packed)));
			}));
		}
		for (GlobalPos place : places) {
			if (stays(place, rewinder)) {
				placesLeft.add(place);
			}
		}
		Predicate<Side> outside = side -> playersLeft.contains(side.who())
				|| !session.reaches(side.at().dimension(), ChunkPos.asLong(side.at().pos()))
				&& !named.contains(side.who());
		returned = session.ofSquare() && session.request().survivesRewinds()
				? new ReturnedItems(runtime.server, live, outside, moves) : null;
		Predicate<Side> stays = side -> stays(side, uuid -> session.ledger.created.contains(uuid)
				&& EntityWork.isLeftOutThere(session, uuid, live.get(uuid)));
		origins = !trace ? null : new Origins(runtime.server.getLevel(session.levels.keySet().iterator().next()),
				session, moves, live, placesLeft, stays, returned);
		if (!trace && returned != null) moves.reclaim(session, stays, runtime.server.registryAccess(), returned);
		if (origins != null) {
			placesLeft.addAll(origins.places());
		}
	}

	private boolean stays(GlobalPos place, Rewinder rewinder) {
		ServerLevel level = runtime.server.getLevel(place.dimension());
		LevelImage image = session.levels.get(place.dimension());
		return level == null || image == null || !session.reaches(place.dimension(), ChunkPos.asLong(place.pos()))
				|| request.respectsTimeImmunities()
						&& TimeImmunities.exemptFromRewind(level, place.pos(), image.gameTime, rewinder);
	}

	/** The places that stay and where something went or came from since the mark. */
	Set<GlobalPos> placesLeft() {
		return placesLeft;
	}

	private boolean stays(Side side, Predicate<UUID> leftAlone) {
		return switch (side.kind()) {
			case PLACE -> placesLeft.contains(side.at());
			case ELSEWHERE -> session.ofSquare() || !HistorySettings.rewindSavedData();
			case PLAYER, WORN -> playersLeft.contains(side.who()) || request.untouched().contains(side.who())
					|| !session.players.containsKey(side.who());
			case BEING, ITEM -> leftAlone.test((UUID) side.who()) || request.untouched().contains(side.who())
					|| isStranger(side);
		};
	}

	/**
	 * Whether a session of a square never followed them: they stayed out of it. What came to be in it and has ended
	 * since is not followed any more either, and counts by where it was first.
	 */
	private boolean isStranger(Side side) {
		EntityLedger ledger = session.ledger;
		return session.ofSquare() && !ledger.marked.containsKey(side.who()) && !ledger.created.contains(side.who())
				&& !ledger.turned.containsKey(side.who()) && strangers.computeIfAbsent(side.who(),
						who -> !session.reaches(side.at().dimension(), ChunkPos.asLong(side.at().pos())));
	}

	void prepareCut(EntityWork.Plan entities, List<BlockWork.Undo> blocks, List<BlockWork.BlockEntityUndo> inventories) {
		MachineReturns machines = ItemWatcher.surviving && !session.request().survivesRewinds()
				? new MachineReturns(runtime.server, runtime.items.moves, blocks, inventories, entities) : null;
		cut = runtime.items.moves.prepareCut(session, runtime.wholeWorldSessions(), runtime.server.overworld().getGameTime(),
				side -> stays(side, entities.leftAlone::contains), runtime.server.registryAccess(), origins, returned, machines);
	}

	void commitCut() {
		cut.commit().run();
		runtime.movesCutAt(session);
	}

	/** Once the rewind stands. */
	void pay(KeptStands kept) {
		for (Parted parted : cut.parted()) {
			ForeignCode.run(() -> give(parted, putBack(parted, kept.without(parted.stack()))), failure -> LOGGER.error(
					"World history: after a rewind, {} could not be given back", parted, failure));
		}
		if (origins != null) {
			origins.over().forEach(over -> Leftovers.lay(runtime.server.getLevel(over.at().dimension()), over.at().pos(),
					over.stacks().stream().map(kept::without).filter(stack -> !stack.isEmpty()).toList()));
		}
	}

	private ItemStack putBack(Parted parted, ItemStack stack) {
		Side to = origins != null ? origins.container(parted) : null;
		if (to == null || stack.isEmpty()) return stack;
		GlobalPos at = to.at();
		ServerLevel level = runtime.server.getLevel(at.dimension());
		List<ItemStack> rest;
		if (to.who() instanceof UUID uuid) {
			Entity cart = level != null ? level.getEntity(uuid) : null;
			if (cart == null) return stack;
			rest = EntityCopies.handOn(cart, List.of(stack));
		}
		else {
			BlockEntity block = level != null && level.isLoaded(at.pos()) ? level.getBlockEntity(at.pos()) : null;
			if (block == null) return stack;
			rest = BlockCopies.fitIn(block, List.of(stack));
			BlockPos other = block instanceof ChestBlockEntity ? Halves.other(at.pos(), block.getBlockState()) : null;
			if (!rest.isEmpty() && other != null && level.isLoaded(other) && level.getBlockEntity(other) instanceof ChestBlockEntity half) {
				rest = BlockCopies.fitIn(half, rest);
			}
		}
		int left = rest.stream().mapToInt(ItemStack::getCount).sum();
		if (left < stack.getCount() && !to.equals(parted.owner())) {
			runtime.items.moves.putBack(parted.owner(), to, stack.copyWithCount(stack.getCount() - left),
					runtime.server.registryAccess(), level.getGameTime());
		}
		return stack.copyWithCount(left);
	}

	private void give(Parted parted, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		ServerPlayer player = parted.owner().who() instanceof UUID uuid
				? runtime.server.getPlayerList().getPlayer(uuid) : null;
		List<ItemEntity> laid;
		if (player == null) {
			ServerLevel level = runtime.server.getLevel(parted.at().dimension());
			if (level == null) {
				throw new IllegalStateException("The level is gone");
			}
			laid = Leftovers.lay(level, parted.at().pos(), List.of(stack));
		}
		else {
			laid = Leftovers.lay(player.serverLevel(), player.position(),
					player.isDeadOrDying() ? List.of(stack) : putIntoTheBag(player, stack));
		}
		laid.forEach(item -> runtime.items.laid(parted.owner(), item));
	}

	/** @return what finds no room */
	private static List<ItemStack> putIntoTheBag(ServerPlayer player, ItemStack stack) {
		List<ItemStack> over = new ArrayList<>();
		for (int left = stack.getCount(); left > 0; left -= stack.getMaxStackSize()) {
			ItemStack part = stack.copyWithCount(Math.min(left, stack.getMaxStackSize()));
			// in creative mode the bag swallows what finds no room
			if (!player.hasInfiniteMaterials() || player.getInventory().getFreeSlot() >= 0) {
				player.getInventory().add(part);
			}
			if (!part.isEmpty()) {
				over.add(part);
			}
		}
		return over;
	}
}
