package rotp.core.api.loot;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.bus.api.Event;

/** A brushable block's first special loot roll on the game bus, before the vanilla loot table is unpacked. */
public final class SuspiciousBlockLootEvent extends Event {

	public enum Stage {
		BEFORE_STAND_ARROW,
		AFTER_STAND_ARROW_MISS
	}

	private final ServerLevel level;
	private final ServerPlayer player;
	private final BrushableBlockEntity block;
	@Nullable private final ResourceKey<LootTable> lootTable;
	private final Stage stage;
	private ItemStack loot = ItemStack.EMPTY;

	public SuspiciousBlockLootEvent(ServerLevel level, ServerPlayer player, BrushableBlockEntity block,
			@Nullable ResourceKey<LootTable> lootTable, Stage stage) {
		this.level = level;
		this.player = player;
		this.block = block;
		this.lootTable = lootTable;
		this.stage = stage;
	}

	public ServerLevel getLevel() { return level; }
	public ServerPlayer getPlayer() { return player; }
	public BrushableBlockEntity getBlock() { return block; }
	@Nullable public ResourceKey<LootTable> getLootTable() { return lootTable; }
	public Stage getStage() { return stage; }
	public ItemStack getLoot() { return loot; }

	/** The first nonempty offer wins. Callers can check {@link #getLoot()} before creating a reward. */
	public void offerLoot(ItemStack stack) {
		if (loot.isEmpty()) {
			loot = stack;
		}
	}

	/** True once this block has made its special roll, even if no special loot was offered. */
	public static boolean hasRolled(BrushableBlockEntity block) {
		return ((RollState) block).rotp$hasRolledSpecialLoot();
	}

	public interface RollState {
		boolean rotp$hasRolledSpecialLoot();
	}
}
