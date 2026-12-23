package rotp.core.subsystems.history.copy;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.EntityWork;
import rotp.core.subsystems.history.image.StandProofHistory;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Items that belong to a thing which no longer takes them lie down where it stands. */
public final class Leftovers {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** One storage can hold more than a world bears as items on the ground. */
	public static final int MAX_LAID_STACKS = 1024;

	private Leftovers() {}

	public static List<ItemEntity> lay(ServerLevel level, BlockPos pos, List<ItemStack> stacks) {
		return lay(level, new Vec3(pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5), stacks);
	}

	/**
	 * @param stacks of any size; they are laid in stacks of their usual size
	 * @return the items that lie there now
	 */
	public static List<ItemEntity> lay(ServerLevel level, Vec3 at, List<ItemStack> stacks) {
		List<ItemEntity> items = new ArrayList<>();
		int laid = 0;
		long lost = 0L;
		for (ItemStack stack : stacks) {
			for (int left = stack.getCount(); left > 0; left -= stack.getMaxStackSize()) {
				if (laid == MAX_LAID_STACKS) {
					lost += left;
					break;
				}
				ItemStack part = stack.copyWithCount(Math.min(left, stack.getMaxStackSize()));
				ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, part, 0.0, 0.0, 0.0);
				item.setDefaultPickUpDelay();
				if (StandProofHistory.keepsStack(part)) {
					// there may be no other, and nobody near who sees it
					item.setUnlimitedLifetime();
				}
				if (enter(item)) {
					items.add(item);
				}
				else {
					LOGGER.error("World history: {} could not be laid down at {} in {} and is gone", part,
							BlockPos.containing(at).toShortString(), level.dimension().location());
				}
				laid++;
			}
		}
		if (lost > 0L) {
			LOGGER.error("World history: {} items at {} in {} found no place and are gone: more than {} stacks were left over", lost,
					BlockPos.containing(at).toShortString(), level.dimension().location(), MAX_LAID_STACKS);
		}
		return items;
	}

	/**
	 * Puts an item into its level that belongs to somebody: a mod that turns newcomers away has no say in it.
	 *
	 * @return false if it is gone; one that a mod takes out or empties as it comes goes on as something else
	 */
	public static boolean enter(ItemEntity item) {
		ServerLevel level = (ServerLevel) item.level();
		ForeignCode.run(() -> level.addFreshEntity(item), failure -> LOGGER.error(
				"World history: another mod failed as {} was laid down at {} in {}", item.getItem(),
				item.blockPosition().toShortString(), level.dimension().location(), failure));
		return item.isAddedToLevel() || item.isRemoved() || item.getItem().isEmpty()
				|| EntityWork.enterUnasked(HistoryRuntime.of(level.getServer()), item);
	}
}
