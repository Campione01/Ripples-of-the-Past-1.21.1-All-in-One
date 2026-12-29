package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.d4c.D4CNpcCustody;

@Mixin(Mob.class)
abstract class CorpseConversionMixin {
    // LivingConversionEvent.Post comes after the discard, when the parts already lie on the ground.
    @Inject(method = "convertTo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;discard()V"))
    private void d4c$handOverParts(EntityType<?> type, boolean transferInventory, CallbackInfoReturnable<Mob> callback,
            @Local Mob into) {
        // One whose join was refused would take the parts out of the world with it.
        if (into.isAddedToLevel()) D4CNpcCustody.turnedInto((Mob) (Object) this, into);
    }
}
