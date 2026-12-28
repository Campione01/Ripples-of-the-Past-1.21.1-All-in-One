package rotp.addons.twoh.overwrite.conversion.body.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.body.BodyFooting;
import rotp.addons.twoh.overwrite.conversion.body.BodyNature;
import rotp.addons.twoh.overwrite.conversion.body.BodyShape;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;

/** After Pehkui, whose scale is that of the being and not of the block it is. */
@Mixin(value = LivingEntity.class, priority = 1500)
abstract class WalkingBodyLivingMixin {
    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void twoh$blockWithstands(DamageSource source, CallbackInfoReturnable<Boolean> result) {
        if (BodyNature.withstands((LivingEntity) (Object) this, source)) result.setReturnValue(true);
    }

    @ModifyReturnValue(method = "getDimensions", at = @At("RETURN"))
    private EntityDimensions twoh$asLargeAsItsBlock(EntityDimensions size) {
        WalkingForm form = WalkingForms.of((LivingEntity) (Object) this);
        return form == null || form.isPortal() ? size : BodyShape.size(form.block());
    }

    @ModifyReturnValue(method = "canBeSeenAsEnemy", at = @At("RETURN"))
    private boolean twoh$nobodyHuntsABlock(boolean seen) {
        return seen && WalkingForms.of((LivingEntity) (Object) this) == null;
    }

    /** Who aims at a settled one aims at its block. */
    @ModifyReturnValue(method = "isPickable", at = @At("RETURN"))
    private boolean twoh$blockIsInFront(boolean pickable) {
        if (!pickable) return false;
        WalkingBody body = Walkers.bodyOf((LivingEntity) (Object) this);
        return body == null || !body.isInWorld();
    }

    @ModifyReturnValue(method = "isPushable", at = @At("RETURN"))
    private boolean twoh$blockIsNotPushed(boolean pushable) {
        return pushable && WalkingForms.of((LivingEntity) (Object) this) == null;
    }

    /** A block has no voice, neither while it walks nor when it breaks. */
    @Inject(method = "makeSound", at = @At("HEAD"), cancellable = true)
    private void twoh$blockIsMute(@Nullable SoundEvent voice, CallbackInfo callback) {
        if (WalkingForms.of((LivingEntity) (Object) this) != null) callback.cancel();
    }

    @ModifyExpressionValue(method = "handleEntityEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getDeathSound()Lnet/minecraft/sounds/SoundEvent;"))
    @Nullable
    private SoundEvent twoh$blockDiesMute(@Nullable SoundEvent voice) {
        return WalkingForms.of((LivingEntity) (Object) this) == null ? voice : null;
    }

    /** It has long been broken when the game takes the body away. */
    @Inject(method = "makePoofParticles", at = @At("HEAD"), cancellable = true)
    private void twoh$blockLeavesNoCloud(CallbackInfo callback) {
        if (WalkingForms.of((LivingEntity) (Object) this) != null) callback.cancel();
    }

    @ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState twoh$slidesOnWalkingBlock(BlockState below) {
        return BodyFooting.under((LivingEntity) (Object) this, below);
    }

    @WrapMethod(method = "checkFallDamage")
    private void twoh$landOnWalkingBlock(double way, boolean onGround, BlockState state, BlockPos pos, Operation<Void> original) {
        WalkingBody body = onGround ? BodyFooting.carrier((LivingEntity) (Object) this) : null;
        if (body == null) original.call(way, onGround, state, pos);
        else BodyFooting.onItsBlock(body, (LivingEntity) (Object) this, pos, () -> original.call(way, onGround, state, pos));
    }
}
