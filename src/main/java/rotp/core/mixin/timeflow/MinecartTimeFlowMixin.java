package rotp.core.mixin.timeflow;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import rotp.core.subsystems.time.TimeFlowVehicleSync;
import rotp.core.subsystems.time.TimeFlowVehicles;

@Mixin(AbstractMinecart.class)
public abstract class MinecartTimeFlowMixin extends VehicleEntity {
	@Shadow private boolean onRails;
	@Shadow protected abstract void moveAlongTrack(BlockPos pos, BlockState state);
	@Shadow protected abstract void comeOffTrack();

	protected MinecartTimeFlowMixin(EntityType<?> type, Level level) {
		super(type, level);
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;applyGravity()V"))
	private void jojo_ripples$beginCartMotion(AbstractMinecart cart, Operation<Void> original,
			@Share("cartFieldRate") LocalFloatRef fieldRate, @Share("cartSteps") LocalIntRef steps) {
		float rate = TimeFlowVehicles.motionRate(cart);
		fieldRate.set(rate);
		TimeFlowVehicleSync.beforeMotion(cart, rate);
		steps.set(Float.isNaN(rate) ? 1 : TimeFlowVehicles.steps((ServerLevel) cart.level(), cart, rate));
		if (steps.get() > 0) {
			original.call(cart);
		}
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;moveAlongTrack(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"))
	private void jojo_ripples$advanceCartOnRail(AbstractMinecart cart, BlockPos pos, BlockState state,
			Operation<Void> original, @Share("cartSteps") LocalIntRef steps) {
		if (steps.get() > 0) {
			original.call(cart, pos, state);
		}
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;comeOffTrack()V"))
	private void jojo_ripples$advanceCartOffRail(AbstractMinecart cart, Operation<Void> original,
			@Share("cartSteps") LocalIntRef steps) {
		if (steps.get() > 0) {
			original.call(cart);
		}
	}

	@Inject(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;checkInsideBlocks()V"), require = 1)
	private void jojo_ripples$advanceExtraCartMotion(CallbackInfo ci,
			@Share("cartFieldRate") LocalFloatRef fieldRate, @Share("cartSteps") LocalIntRef steps) {
		int stepCount = steps.get();
		if (stepCount <= 1) {
			return;
		}
		AbstractMinecart cart = (AbstractMinecart) (Object) this;
		ServerLevel level = (ServerLevel) cart.level();
		for (int step = 1; step < stepCount; step++) {
			// The rail position lookup itself checks the block below the cart.
			var at = cart.chunkPosition();
			var chunk = level.getChunkSource().getChunkNow(at.x, at.z);
			if (chunk == null || !TimeFlowVehicles.takeExtraStep(level, cart, fieldRate.get())) {
				break;
			}
			applyGravity();
			// Resolve the rail again after movement so curves, slopes, and derailment use the actual next position.
			BlockPos pos = cart.getCurrentRailPosition();
			BlockState state = chunk.getBlockState(pos);
			onRails = BaseRailBlock.isRail(state);
			if (onRails && cart.canUseRail()) {
				moveAlongTrack(pos, state);
				if (state.getBlock() instanceof PoweredRailBlock rail && rail.isActivatorRail()) {
					cart.activateMinecart(pos.getX(), pos.getY(), pos.getZ(), state.getValue(PoweredRailBlock.POWERED));
				}
			}
			else {
				comeOffTrack();
			}
		}
	}

	// The cart has its yaw of this tick only after the motion: the pose for its clients is read at the end.
	@Inject(method = "tick", at = @At("TAIL"), require = 1)
	private void jojo_ripples$sendFieldCartPose(CallbackInfo ci) {
		if (!level().isClientSide) {
			TimeFlowVehicleSync.afterMotion(this);
		}
	}
}
