package rotp.addons.maidinheaven.compat.tlm.mixin;

import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.maidinheaven.compat.tlm.MihAwakening;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihMilestones;
import rotp.core.powersystem.standpower.StandPower;

@Mixin(value = StandPower.class, remap = false)
abstract class MihStandChangeMixin {
    @Inject(method = "onMobStandChanged", at = @At("TAIL"), require = 1)
    private void mih$whitesnake(Mob mob, boolean hasStand, CallbackInfo ci) {
        if (hasStand && TlmHooks.isMaid(mob) && MihAwakening.WHITESNAKE.equals(MihMaids.standIdOf(mob))) {
            MihMilestones.award(MihMaids.onlineOwner(mob), "whitesnake");
        }
    }
}
