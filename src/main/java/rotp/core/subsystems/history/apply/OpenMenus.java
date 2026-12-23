package rotp.core.subsystems.history.apply;

import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.image.LooseStacks;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * A menu may go on showing a block entity that was replaced, and give out once more what that one held. The game's own
 * menus ask whether their block entity still stands there; not every other one does, so these are closed.
 */
public final class OpenMenus {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** As far as a player reaches, with room for a mod that lets them reach farther. */
	public static final double REACH_BLOCKS = 16.0;

	private OpenMenus() {}

	/**
	 * Closes those of every player near a block entity that these writes replaced or took away. What lies in the menu goes
	 * to the player.
	 */
	static void closeNear(MinecraftServer server, List<BlockWork.Undo> blocks, List<BlockWork.BlockEntityUndo> blockEntities) {
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			if (isOfAnotherMod(player) && (blockEntities.stream().anyMatch(step -> isNear(player, step.level(), step.pos()))
					|| blocks.stream().anyMatch(step -> step.previousBlockEntity() != null
							&& isNear(player, step.level(), step.pos())))) {
				close(player);
			}
		}
	}

	private static boolean isNear(ServerPlayer player, ServerLevel level, BlockPos pos) {
		return player.level() == level && pos.closerToCenterThan(player.position(), REACH_BLOCKS);
	}

	/** Closes the player's menu if it is another mod's. */
	public static void closeOfAnotherMod(ServerPlayer player) {
		if (isOfAnotherMod(player)) {
			close(player);
		}
	}

	/** Whether the player has a menu open that may show what is gone, or hold what the player's data does not say. */
	static boolean isOfAnotherMod(ServerPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		return menu != player.inventoryMenu && !LooseStacks.isOfTheGame(menu);
	}

	/** Closes whatever the player has open; what lies in it goes to the inventory. */
	public static void close(ServerPlayer player) {
		Class<?> menu = player.containerMenu.getClass();
		if (!ForeignCode.run(player::closeContainer, failure -> LogOnce.warn(LOGGER, menu,
				"World history: the menu {} failed as it was closed", menu.getName(), failure))) {
			player.containerMenu = player.inventoryMenu;
		}
	}
}
