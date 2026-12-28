package rotp.addons.twoh.overwrite.conversion.body.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;

/** Whoever is a settled block sees, reaches and shoots out of that and never meets it. */
@Mixin(ClipContext.class)
abstract class SettledSightMixin {
    @Unique @Nullable private WalkingBody twoh$around;

    @Inject(method = "<init>(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/ClipContext$Block;Lnet/minecraft/world/level/ClipContext$Fluid;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("TAIL"))
    private void twoh$looksOutOfItsBlock(Vec3 from, Vec3 to, ClipContext.Block block, ClipContext.Fluid fluid, Entity entity,
            CallbackInfo callback) {
        // Other mods let a look without anybody pass here.
        twoh$around = entity == null ? null : Walkers.settledAround(entity);
    }

    @ModifyReturnValue(method = {"getBlockShape", "getFluidShape"}, at = @At("RETURN"))
    private VoxelShape twoh$passesItsBlock(VoxelShape shape, @Local(argsOnly = true) BlockPos pos) {
        return twoh$around != null && twoh$around.isSettledIn(pos) ? Shapes.empty() : shape;
    }
}
