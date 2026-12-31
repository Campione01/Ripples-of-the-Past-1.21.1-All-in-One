package rotp.core.mixin.timestop;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.timestop.StoppedTime;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;

@Mixin(BaseFireBlock.class)
public abstract class TimeStopFireBlockMixin {
	@Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$kindleNobodyWhoMovesInStoppedTime(BlockState state, Level level, BlockPos pos, Entity entity,
			CallbackInfo ci) {
		if (StoppedTime.movesIn(entity)) {
			ci.cancel();
		}
	}
}
