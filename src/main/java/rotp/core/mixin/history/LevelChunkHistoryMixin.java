package rotp.core.mixin.history;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.HistoryChunk;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The world-history service's one block hook, and its writer that puts a block back without the block's own
 * reactions. With no session open the hook reads one flag.
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkHistoryMixin implements HistoryChunk {
	@Shadow private boolean loaded;

	@Unique @Nullable private Object jojo_ripples$historyBindings;
	@Unique private int jojo_ripples$historyEpoch;
	@Unique private boolean jojo_ripples$silentWrite;

	// at the head: onRemove can change the same block again inside the call, so a later hook would see the wrong state
	@Inject(method = "setBlockState", at = @At("HEAD"))
	private void jojo_ripples$journalBlock(BlockPos pos, BlockState state, boolean isMoving,
			CallbackInfoReturnable<BlockState> cir) {
		if (BlockJournal.active && !jojo_ripples$silentWrite) {
			BlockJournal.beforeWrite((LevelChunk) (Object) this, pos, state);
		}
	}

	@WrapWithCondition(method = "setBlockState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/state/BlockState;onRemove(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
	private boolean jojo_ripples$removalCallback(BlockState old, Level level, BlockPos pos, BlockState state,
			boolean isMoving) {
		return !jojo_ripples$silentWrite;
	}

	@WrapWithCondition(method = "setBlockState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/state/BlockState;onPlace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
	private boolean jojo_ripples$placementCallback(BlockState state, Level level, BlockPos pos, BlockState old,
			boolean isMoving) {
		return !jojo_ripples$silentWrite;
	}

	// a new chunk's shapes and fluids settle here, into its neighbours too: generation, not a change since a mark
	@Inject(method = "postProcessGeneration", at = @At("HEAD"))
	private void jojo_ripples$generationBegins(CallbackInfo ci) {
		BlockJournal.generating++;
	}

	@Inject(method = "postProcessGeneration", at = @At("RETURN"))
	private void jojo_ripples$generationEnds(CallbackInfo ci) {
		if (BlockJournal.generating > 0) {
			BlockJournal.generating--;
		}
	}

	@Override
	@Nullable
	public Object jojo_ripples$historyBindings() {
		return jojo_ripples$historyBindings;
	}

	@Override
	public int jojo_ripples$historyEpoch() {
		return jojo_ripples$historyEpoch;
	}

	@Override
	public void jojo_ripples$setHistoryBindings(Object bindings, int epoch) {
		jojo_ripples$historyBindings = bindings;
		jojo_ripples$historyEpoch = epoch;
	}

	@Override
	public boolean jojo_ripples$historyLoaded() {
		return loaded;
	}

	@Override
	@Nullable
	public BlockState jojo_ripples$setBlockStateSilently(BlockPos pos, BlockState state) {
		LevelChunk self = (LevelChunk) (Object) this;
		BlockState old = self.getBlockState(pos);
		if (old == state) {
			return null;
		}
		// what the suppressed onRemove would have done to the block entity, without its drops
		if (old.hasBlockEntity() && (!old.is(state.getBlock()) || !state.hasBlockEntity())) {
			self.removeBlockEntity(pos);
		}
		boolean nested = jojo_ripples$silentWrite;
		jojo_ripples$silentWrite = true;
		try {
			return self.setBlockState(pos, state, false);
		}
		finally {
			jojo_ripples$silentWrite = nested;
		}
	}
}
