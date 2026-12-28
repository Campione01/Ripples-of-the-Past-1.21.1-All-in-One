package rotp.addons.twoh.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.OverwriteStates;

@Mixin(LivingEntity.class)
abstract class LoadedHealthMixin {
    // The saved health is cut to the maximum of that moment, and the records would raise that only later.
    @Inject(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void twoh$raiseMaximumFirst(CompoundTag saved, CallbackInfo ci) {
        OverwriteStates.attachMaxHealth((LivingEntity) (Object) this);
    }
}
