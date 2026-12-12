package rotp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.adventure.SpawnArrowsInSusBlocks;
import rotp.core.api.loot.SuspiciousBlockLootEvent;
import rotp.core.api.loot.SuspiciousBlockLootEvent.Stage;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.NeoForge;

@Mixin(BrushableBlockEntity.class)
public abstract class SusBlocksLoot extends BlockEntity implements SuspiciousBlockLootEvent.RollState {
	public SusBlocksLoot(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
		super(type, pos, blockState);
	}

	@Shadow private ItemStack item = ItemStack.EMPTY;
	@Shadow private ResourceKey<LootTable> lootTable;
	@Unique private boolean rolledSpecialLoot = false;

	@Inject(method = "unpackLootTable", at = @At("HEAD"))
	public void replaceUnpackedItem(Player player, CallbackInfo ci) {
		if (rolledSpecialLoot || !(level instanceof ServerLevel serverLevel)) {
			return;
		}
		rolledSpecialLoot = true;
		if (this.item.isEmpty()) {
			ItemStack specialLoot = rotp$addonLoot(player, serverLevel, Stage.BEFORE_STAND_ARROW);
			if (specialLoot.isEmpty()) {
				specialLoot = SpawnArrowsInSusBlocks.standArrowToPut(player, serverLevel, getBlockPos());
			}
			if (specialLoot.isEmpty()) {
				specialLoot = rotp$addonLoot(player, serverLevel, Stage.AFTER_STAND_ARROW_MISS);
			}
			if (!specialLoot.isEmpty()) {
				this.item = specialLoot;
				this.lootTable = null;
			}
		}
		setChanged();
	}

	@Unique
	private ItemStack rotp$addonLoot(Player player, ServerLevel level, Stage stage) {
		if (!(player instanceof ServerPlayer brusher)) {
			return ItemStack.EMPTY;
		}
		return NeoForge.EVENT_BUS.post(new SuspiciousBlockLootEvent(level, brusher,
				(BrushableBlockEntity) (Object) this, lootTable, stage)).getLoot();
	}

	@Override
	public boolean rotp$hasRolledSpecialLoot() {
		return rolledSpecialLoot;
	}

	@Inject(method = "saveAdditional", at = @At("TAIL"))
	public void rotp$saveAdditional(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
		tag.putBoolean(JojoMod.MOD_ID + ":rolledSpecialLoot", rolledSpecialLoot);
	}

	@Inject(method = "loadAdditional", at = @At("TAIL"))
	public void rotp$loadAdditional(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
		rolledSpecialLoot = tag.getBoolean(JojoMod.MOD_ID + ":rolledSpecialLoot");
		if (level != null && level.isClientSide()) {
			SpawnArrowsInSusBlocks.onItemSynchedToClient(this, item);
		}
	}
	
}
