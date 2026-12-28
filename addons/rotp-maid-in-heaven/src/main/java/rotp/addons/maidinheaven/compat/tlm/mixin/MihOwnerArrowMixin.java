package rotp.addons.maidinheaven.compat.tlm.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.UUID;
import net.minecraft.world.entity.OwnableEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.init.ModStatusEffects;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.compat.tlm.MihConstitution;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.api.stand.StandVirusMobGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;

@Mixin(value = StandVirusActualEffect.class, remap = false)
abstract class MihOwnerArrowMixin {
    @Shadow protected UUID standArrowShooterUUID;
    @Shadow protected boolean mobGiverResolutionHandled;
    @Shadow protected boolean stopEffectOnGaveStand;

    // Both the meteorite and the Arrow resolve here, including effects restored from a save.
    @Inject(method = "hurtWithVirus", at = @At("HEAD"), cancellable = true, require = 1)
    private void mih$failedRoll(LivingEntity target, float damage, CallbackInfo ci) {
        if (!TlmHooks.isMaid(target)) return;
        if (!stopEffectOnGaveStand && (mobGiverResolutionHandled || damage >= target.getHealth())) {
            mobGiverResolutionHandled = true;
            target.getPersistentData().putInt("rotp_maid_in_heaven:recovery", 1200);
            target.setHealth(1.0F);
            MihConstitution.weakened(target, standArrowShooterUUID);
            target.removeEffect(ModStatusEffects.STAND_VIRUS);
            ci.cancel();
        }
    }

    @Inject(method = "triggerArrowCriterion", at = @At("HEAD"), require = 1)
    private void mih$mobAwoke(LivingEntity target, CallbackInfo ci) {
        MihConstitution.awakened(target, standArrowShooterUUID);
    }

    @Inject(method = "giveStandFromVirus", at = @At("RETURN"), require = 1)
    private void mih$coreAwoke(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) MihConstitution.awakened(target, standArrowShooterUUID);
    }

    // The guaranteed awakening already resolved at impact. Keep the virus's own draw, damage and grant.
    @WrapOperation(method = "resolveMobGiver(Lnet/minecraft/world/entity/LivingEntity;"
            + "Lrotp/core/api/stand/StandVirusMobGivers$Match;IF)Z", require = 1, at = @At(value = "INVOKE",
            target = "Lrotp/core/api/stand/StandVirusMobGiver;survivalChance(Lrotp/core/api/stand/StandVirusMobGiverContext;)F"))
    private float mih$ownerChance(StandVirusMobGiver giver, StandVirusMobGiverContext context, Operation<Float> original) {
        // The saved shooter identifies the hit even when the level cannot resolve a live shooter at this tick.
        if (standArrowShooterUUID != null && context.target() instanceof OwnableEntity pet
                && standArrowShooterUUID.equals(pet.getOwnerUUID())
                && TlmHooks.isMaid(context.target()) && context.arrowItem().getItem() instanceof StandArrowItem) {
            return (float) MihConstitution.chance(context.target());
        }
        float chance = original.call(giver, context);
        return TlmHooks.isMaid(context.target()) ? (float) MihConstitution.halved(context.target(), chance) : chance;
    }
}
