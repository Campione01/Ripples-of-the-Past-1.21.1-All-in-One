package rotp.addons.twoh.client.overwrite.body.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.overwrite.conversion.body.Walkers;

@Mixin(GameRenderer.class)
abstract class WalkingBodyPickMixin {
    /** A walking block is reached from as far away as one of the world. */
    @WrapOperation(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
            at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/renderer/GameRenderer;filterHitResult("
                    + "Lnet/minecraft/world/phys/HitResult;Lnet/minecraft/world/phys/Vec3;D)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult twoh$reachWalkingBlock(HitResult hit, Vec3 eyes, double entityRange, Operation<HitResult> original,
            @Local(argsOnly = true, ordinal = 0) double blockRange) {
        boolean body = hit instanceof EntityHitResult entity && Walkers.bodyOf(entity.getEntity()) != null;
        return original.call(hit, eyes, body ? Math.max(entityRange, blockRange) : entityRange);
    }
}
