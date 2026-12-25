package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.items.MoveList.Parted;
import rotp.core.subsystems.history.items.MoveList.Side;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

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
	private final Map<Object, Boolean> strangers = new HashMap<>();

	/** @param playersLeft those online who stay as they are, but not those who are as at the mark: they gave nothing */
	GiveBack(HistoryRuntime runtime, WholeWorldSessionImpl session, RewindRequest request, Rewinder rewinder,
			Set<UUID> playersLeft) {
		this.runtime = runtime;
		this.session = session;
		this.request = request;
		this.playersLeft = playersLeft;
		// asked before the apply: what a rule goes by may go back with the world
		for (GlobalPos place : runtime.items.moves.placesSince(session.movesAtMark())) {
			if (stays(place, rewinder)) {
				placesLeft.add(place);
			}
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

	private boolean stays(Side side, EntityWork.Plan entities) {
		return switch (side.kind()) {
			case PLACE -> placesLeft.contains(side.at());
			case ELSEWHERE -> session.ofSquare() || !HistorySettings.rewindSavedData();
			case PLAYER, WORN -> playersLeft.contains(side.who()) || request.untouched().contains(side.who())
					|| !session.players.containsKey(side.who());
			case BEING, ITEM -> entities.leftAlone.contains(side.who()) || request.untouched().contains(side.who())
					|| isStranger(side);
		};
	}

	/**
	 * Whether a session of a square never followed them: they stayed out of it. What came to be in it and has ended
	 * since is not followed any more either, and counts by where it was first.
	 */
	private boolean isStranger(Side side) {
		return session.ofSquare() && !session.ledger.marked.containsKey(side.who()) && strangers.computeIfAbsent(side.who(),
				who -> !session.reaches(side.at().dimension(), ChunkPos.asLong(side.at().pos())));
	}

	/** Once the rewind stands. */
	void pay(EntityWork.Plan entities, KeptStands kept) {
		List<Parted> parting = runtime.items.moves.takeBack(session.movesAtMark(), session.markGameTime(),
				side -> stays(side, entities), runtime.server.registryAccess());
		runtime.movesCutAt(session);
		for (Parted parted : parting) {
			ForeignCode.run(() -> give(parted, kept.without(parted.stack())), failure -> LOGGER.error(
					"World history: after a rewind, {} could not be given back", parted, failure));
		}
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
