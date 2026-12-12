package rotp.addons.maidinheaven.compat.tlm.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.UUID;
import net.minecraft.world.entity.OwnableEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.core.api.stand.StandVirusMobGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;

@Mixin(value = StandVirusActualEffect.class, remap = false)
abstract class MihOwnerArrowMixin {
    @Shadow protected UUID standArrowShooterUUID;

    // The guaranteed awakening already resolved at impact. Keep the virus's own draw, damage and grant.
    @WrapOperation(method = "resolveMobGiver(Lnet/minecraft/world/entity/LivingEntity;"
            + "Lrotp/core/api/stand/StandVirusMobGivers$Match;IF)Z", require = 1, at = @At(value = "INVOKE",
            target = "Lrotp/core/api/stand/StandVirusMobGiver;survivalChance(Lrotp/core/api/stand/StandVirusMobGiverContext;)F"))
    private float mih$ownerChance(StandVirusMobGiver giver, StandVirusMobGiverContext context, Operation<Float> original) {
        // The saved shooter identifies the hit even when the level cannot resolve a live shooter at this tick.
        if (standArrowShooterUUID != null && context.target() instanceof OwnableEntity pet
                && standArrowShooterUUID.equals(pet.getOwnerUUID())
                && TlmHooks.isMaid(context.target()) && context.arrowItem().getItem() instanceof StandArrowItem) {
            return MihConfig.OWNER_ARROW_AWAKEN_CHANCE.get().floatValue();
        }
        return original.call(giver, context);
    }
}
