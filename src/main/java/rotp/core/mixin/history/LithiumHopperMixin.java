package rotp.core.mixin.history;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.core.subsystems.history.items.LithiumHopperMove;

@Mixin(HopperBlockEntity.class)
abstract class LithiumHopperMixin {
	@WrapMethod(method = "ejectItems")
	private static boolean jojo_ripples$push(Level level, BlockPos pos, HopperBlockEntity hopper, Operation<Boolean> push) {
		try (var frame = LithiumHopperMove.open(level, hopper)) {
			return push.call(level, pos, hopper);
		}
	}

	@WrapMethod(method = "suckInItems")
	private static boolean jojo_ripples$pull(Level level, Hopper hopper, Operation<Boolean> pull) {
		try (var frame = LithiumHopperMove.open(level, hopper)) {
			return pull.call(level, hopper);
		}
	}

	@ModifyExpressionValue(method = "ejectItems", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;getAttachedContainer("
					+ "Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
					+ "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;)Lnet/minecraft/world/Container;"))
	private static Container jojo_ripples$destination(Container to, Level level, BlockPos pos, HopperBlockEntity hopper) {
		LithiumHopperMove.between(hopper, hopper, to);
		return to;
	}

	@ModifyExpressionValue(method = "suckInItems", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;getSourceContainer("
					+ "Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/entity/Hopper;"
					+ "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/Container;"))
	private static Container jojo_ripples$source(Container from, Level level, Hopper hopper) {
		LithiumHopperMove.between(hopper, from, hopper);
		return from;
	}
}
