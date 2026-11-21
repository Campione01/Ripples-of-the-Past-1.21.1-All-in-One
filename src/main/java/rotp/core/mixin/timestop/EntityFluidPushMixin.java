package rotp.core.mixin.timestop;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

@Mixin(Entity.class)
public abstract class EntityFluidPushMixin {
    @WrapOperation(method = "updateFluidHeightAndDoFluidPushing()V", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;getFlow(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"),
            require = 1)
    private Vec3 jojo_ripples$cancelFluidPushInTimeStop(FluidState fluidState, BlockGetter blocks, BlockPos blockPos,
            Operation<Vec3> original) {
        Entity entity = (Entity) (Object) this;
        Level level = entity.level();
        if (level.isClientSide() && TimeStopState.isClientPhysicsCovered(level, entity.chunkPosition())) {
            return Vec3.ZERO;
        }
        if (level instanceof ServerLevel serverLevel) {
            var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
            if (serverLevel.hasData(attachmentType) && serverLevel.getData(attachmentType).isTimeStopped(entity)) {
                return Vec3.ZERO;
            }
        }
        return original.call(fluidState, blocks, blockPos);
    }
}
