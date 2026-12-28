package rotp.core.impl.stands.crazydiamond.brokenblocks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import rotp.core.init.ModItemDataComponents;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.crazydiamond.brokenblocks.EntityMadeFromBlock.EntityReference;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public class PrevBlockInfo {
	public final BlockPos pos;
	public final BlockState state;

	// Only in-place elemental changes have an expected result. The client still receives
	// the original state via the existing preview packet. The server authorizes placement.
	@Nullable private BlockState elementResult;

	public static PrevBlockInfo elementChange(BlockPos pos, BlockState before, BlockState after) {
		PrevBlockInfo info = new PrevBlockInfo(pos.immutable(), before, List.of());
		info.elementResult = after;
		return info;
	}

	public boolean isElementChange() {
		return elementResult != null;
	}

	public boolean matchesElementResult(BlockState current) {
		// Vanilla frosted ice ages several times before thawing.
		return elementResult == current || elementResult != null && elementResult.is(Blocks.FROSTED_ICE)
				&& current.is(Blocks.FROSTED_ICE);
	}

	public final List<ItemStack> drops;
	public boolean hasAnchorDrop;
	private int xp = 0;
	public List<EntityReference> blockShards;

	public boolean alwaysKeepNBT;
//	private int tickCount = 0;

	public PrevBlockInfo(BlockPos pos, BlockState state, List<ItemStack> drops) {
		this.pos = pos;
		this.state = state;
		
		this.drops = new ArrayList<>(drops.size());
		for (ItemStack droppedItem : drops) {
			boolean foundMatching = false;
			for (ItemStack recordedCost : this.drops) {
				if (CrazyDRestoreTerrainAbility.stacksMatch(recordedCost, droppedItem)) {
					recordedCost.setCount(recordedCost.getCount() + droppedItem.getCount());
					foundMatching = true;
					break;
				}
			}
			if (!foundMatching) {
				this.drops.add(droppedItem.copy());
			}
		}
		this.hasAnchorDrop = this.drops.stream().anyMatch(item -> item.has(ModItemDataComponents.ORIGINAL_POS));
		this.alwaysKeepNBT |= this.hasAnchorDrop;
	}

	public void setDroppedXp(int xp) {
		this.xp = xp;
	}

	public int getDroppedXp() {
		return xp;
	}

	public void withEntities(EntityMadeFromBlock... blockShardEntities) {
		this.blockShards = Arrays.stream(blockShardEntities).map(EntityReference::makeStorage).collect(Collectors.toList());
	}


	@Nullable
	public CompoundTag toNBT(HolderLookup.Provider registries, boolean keepEverything) {
		if (!(keepEverything || this.alwaysKeepNBT)) {
			return null;
		}
		
		CompoundTag nbt = new CompoundTag();
		BlockPos.CODEC.encodeStart(NbtOps.INSTANCE, pos).ifSuccess(
				tag -> nbt.put("Pos", tag));
		BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state).ifSuccess(
				tag -> nbt.put("State", tag));
		if (elementResult != null) {
			Tag result = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, elementResult).result().orElse(null);
			if (result == null) return null;
			nbt.put("ElementResult", result);
		}
		nbt.putBoolean("Keep", alwaysKeepNBT);
		
		ListTag itemsNBT = new ListTag();
		for (ItemStack stack : drops) {
			itemsNBT.add(stack.save(registries));
		}
		nbt.put("Drops", itemsNBT);
		nbt.putInt("Xp", xp);

		return nbt;
	}

	@Nullable
	public static PrevBlockInfo fromNBT(CompoundTag nbt, HolderLookup.Provider registries, boolean loadEverything) {
		if (!(
				nbt.contains("Pos") &&
				nbt.contains("State") && 
				nbt.contains("Drops", Tag.TAG_LIST))) {
			return null;
		}
		
		boolean keepNBT = nbt.getBoolean("Keep");
		if (!(keepNBT || loadEverything)) return null;

		List<ItemStack> drops = new ArrayList<>();
		ListTag dropsNBT = nbt.getList("Drops", Tag.TAG_COMPOUND);
		for (Tag nbtElement : dropsNBT) {
			CompoundTag itemNBT = (CompoundTag) nbtElement;
			ItemStack item = ItemStack.parseOptional(registries, itemNBT);
			if (!item.isEmpty()) {
				drops.add(item);
			}
		}
		
		BlockPos pos = BlockPos.CODEC.parse(NbtOps.INSTANCE, nbt.get("Pos")).result().orElse(null);
		if (pos == null) return null;
		BlockState state = BlockState.CODEC.parse(NbtOps.INSTANCE, nbt.get("State")).result().orElse(null);
		if (state == null) return null;

		PrevBlockInfo block = new PrevBlockInfo(pos, state, drops);
		if (nbt.contains("ElementResult")) {
			block.elementResult = BlockState.CODEC.parse(NbtOps.INSTANCE, nbt.get("ElementResult")).result().orElse(null);
			if (block.elementResult == null) return null;
		}
		block.alwaysKeepNBT = keepNBT;
		block.xp = nbt.getInt("Xp");
		return block;
	}
	
	public static final StreamCodec<RegistryFriendlyByteBuf, PrevBlockInfo> STREAM_CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, block -> block.pos, 
			ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY), block -> block.state, 
//			ItemStack.LIST_STREAM_CODEC, block -> block.drops,
			ByteBufCodecs.BOOL, block -> block.hasAnchorDrop, 
			(BlockPos pos, BlockState state, Boolean hasAnchorDrop) -> {
				PrevBlockInfo block = new PrevBlockInfo(pos, state, Collections.emptyList());
				block.hasAnchorDrop = hasAnchorDrop;
				return block;
			});

}