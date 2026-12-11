package rotp.addons.scarymonsters.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.scarymonsters.object.SourcePose;

@Mixin(Entity.class)
abstract class PosedEntityMixin {
    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$takeBeforeHurt(DamageSource source, CallbackInfoReturnable<Boolean> result) {
        if (SourcePose.breakEntity((Entity) (Object) this, source)) result.setReturnValue(true);
    }

    @Inject(method = "kill", at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$takeBeforeKill(CallbackInfo result) {
        if (SourcePose.breakEntity((Entity) (Object) this, null)) result.cancel();
    }

    @Inject(method = "spawnAtLocation(Lnet/minecraft/world/item/ItemStack;F)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$skipDropAfterTakingSource(ItemStack stack, float offset, CallbackInfoReturnable<ItemEntity> result) {
        if (SourcePose.sourceTaken((Entity) (Object) this)) result.setReturnValue(null);
    }

    @Inject(method = "setRemoved", at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$takeBeforeRemoval(Entity.RemovalReason reason, CallbackInfo result) {
        if (reason.shouldDestroy() && SourcePose.breakEntity((Entity) (Object) this, null)) result.cancel();
    }
}
