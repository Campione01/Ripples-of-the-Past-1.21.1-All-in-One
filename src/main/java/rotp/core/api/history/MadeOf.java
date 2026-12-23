package rotp.core.api.history;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a being was made of, for an ability that keeps that until the being turns back into it. An entity counts before a
 * stack and a stack before a block, if there is more than one.
 *
 * @param entity   a thing or creature with its id, as the game saves it; null for none
 * @param item     the empty stack for none
 * @param block    null for none
 * @param contents what the block held, as the game saves it; null for nothing
 */
public record MadeOf(@Nullable CompoundTag entity, ItemStack item, @Nullable BlockState block,
		@Nullable CompoundTag contents) {
	public MadeOf {
		Objects.requireNonNull(item, "item");
	}
}
