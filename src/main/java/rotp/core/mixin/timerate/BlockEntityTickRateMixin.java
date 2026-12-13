package rotp.core.mixin.timerate;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.time.LevelTickRateState;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A server level's ticking block entities at its BLOCK_ENTITIES rate: held back on the ticks the rate gives none, run
 * again after their own tick above 1 within the level's budget. Each extra run is a whole tick of the wrapper, so the
 * stopped-time and validity checks hold for it too.
 */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BlockEntityTickRateMixin {
	@Shadow @Final private BlockEntity blockEntity;
	@Unique private boolean jojo_ripples$extraTick;
	@Unique private boolean jojo_ripples$ticked;
	@Unique private int jojo_ripples$wanted;

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$holdBackBlockEntity(CallbackInfo ci) {
		jojo_ripples$ticked = false;
		if (!jojo_ripples$extraTick && blockEntity.getLevel() instanceof ServerLevel level) {
			jojo_ripples$wanted = jojo_ripples$blockEntitySteps(level) - 1;
			if (jojo_ripples$wanted < 0) ci.cancel();
		}
	}

	// Reaching the wrapper's tail alone does not mean the machine ran. It may be invalid or outside ticking range.
	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"))
	private void jojo_ripples$countMachineStep(BlockEntityTicker<?> ticker, Level level, BlockPos pos, BlockState state,
			BlockEntity machine, Operation<Void> original) {
		if (jojo_ripples$extraTick && level instanceof ServerLevel server
				&& !LevelTickRateState.takeBlockEntityStep(server, machine)) return;
		original.call(ticker, level, pos, state, machine);
		jojo_ripples$ticked = true;
	}

	@Inject(method = "tick", at = @At("TAIL"), require = 1)
	private void jojo_ripples$runExtraBlockEntityTicks(CallbackInfo ci) {
		if (jojo_ripples$extraTick || !jojo_ripples$ticked || !(blockEntity.getLevel() instanceof ServerLevel level)) {
			return;
		}
		int extra = LevelTickRateState.extraBlockEntitySteps(level, blockEntity, jojo_ripples$wanted);
		if (extra == 0) return;
		jojo_ripples$extraTick = true;
		try {
			for (int i = 0; i < extra && !blockEntity.isRemoved(); i++) {
				jojo_ripples$ticked = false;
				((TickingBlockEntity) (Object) this).tick();
				if (!jojo_ripples$ticked) break;
			}
		}
		finally {
			jojo_ripples$extraTick = false;
		}
	}

	@Unique
	private int jojo_ripples$blockEntitySteps(ServerLevel level) {
		var pos = blockEntity.getBlockPos();
		return LevelTickRateState.blockEntitySteps(level, SectionPos.blockToSectionCoord(pos.getX()),
				SectionPos.blockToSectionCoord(pos.getZ()));
	}
}
