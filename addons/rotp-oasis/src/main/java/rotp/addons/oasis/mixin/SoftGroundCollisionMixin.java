package rotp.addons.oasis.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.oasis.ground.OwnGround;
import rotp.addons.oasis.ground.Sunken;
import rotp.addons.oasis.ground.SunkenBodies;

/** Soft ground is a shape only its own bodies feel. As long as nobody is in any, this costs a block one question. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class SoftGroundCollisionMixin {
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"), cancellable = true)
    private void oasis$soft(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> callback) {
        if (!SunkenBodies.isBusy() && !OwnGround.isBusy()) {
            return;
        }
        VoxelShape own = callback.getReturnValue();
        if (!own.isEmpty() && context instanceof EntityCollisionContext asked && asked.getEntity() instanceof LivingEntity body
                && Sunken.find(body) instanceof Sunken sunken) {
            VoxelShape felt = sunken.feel((BlockState) (Object) this, level, pos, own);
            if (felt != own) {
                callback.setReturnValue(felt);
            }
        }
    }
}
