package rotp.addons.heyya.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.heyya.Detour;

@Mixin(LivingEntity.class)
abstract class DetourStepMixin {
    // Keep taller native steps (e.g. camels) and other abilities' bonuses intact.
    @ModifyReturnValue(method = "maxUpStep", at = @At("RETURN"))
    private float heyYa$stepOverLedges(float height) {
        return height < 1.0F && Detour.assisted((LivingEntity) (Object) this) ? 1.0F : height;
    }
}
