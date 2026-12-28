package rotp.addons.maidinheaven.compat.tlm.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

@Mixin(LivingEntity.class)
abstract class MihRecoveryMixin {
    // Direct health writes bypass the healing event. Never raise a damage result.
    @ModifyVariable(method = "setHealth", at = @At("HEAD"), argsOnly = true, require = 1)
    private float mih$limitHealing(float health) {
        if (health > 1 && (Object) this instanceof TamableAnimal maid && !maid.level().isClientSide()
                && TlmHooks.isMaid(maid) && maid.getPersistentData().getInt("rotp_maid_in_heaven:recovery") > 0) {
            return 1.0F;
        }
        return health;
    }

    @Inject(method = "tick", at = @At("TAIL"), require = 1)
    private void mih$recover(CallbackInfo ci) {
        if ((Object) this instanceof TamableAnimal maid && !maid.level().isClientSide() && TlmHooks.isMaid(maid)) {
            var data = maid.getPersistentData();
            int left = data.getInt("rotp_maid_in_heaven:recovery");
            if (left == 1) data.remove("rotp_maid_in_heaven:recovery");
            else if (left > 1) data.putInt("rotp_maid_in_heaven:recovery", left - 1);
        }
    }
}
