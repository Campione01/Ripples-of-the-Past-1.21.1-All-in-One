package rotp.addons.twoh.mixin.worldrules;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

@Mixin(Entity.class)
public abstract class TwohEntityGravityMixin {
    @Unique
    private static final ResourceLocation TWOH_PREDICTED_GRAVITY =
            ResourceLocation.fromNamespaceAndPath("rotp_twoh", "world_rule_predicted_gravity");

    @Unique
    private boolean twoh$predictsGravity;

    @Inject(method = "getGravity", at = @At("RETURN"), cancellable = true)
    private void twoh$scaleGravity(CallbackInfoReturnable<Double> callback) {
        Entity entity = (Entity) (Object) this;
        double gravity = callback.getReturnValueD();
        if (gravity == 0.0 || !(entity.level() instanceof ServerLevel)) return;
        double multiplier = WorldRuleEnvironment.gravityMultiplier(entity);
        if (multiplier == 1.0) return;
        if (entity instanceof LivingEntity living) {
            var attribute = living.getAttribute(Attributes.GRAVITY);
            if (attribute != null && attribute.hasModifier(TWOH_PREDICTED_GRAVITY)) return;
        } else if (!(entity instanceof ItemEntity || entity instanceof Projectile || entity instanceof FallingBlockEntity)) {
            return;
        }
        callback.setReturnValue(gravity * multiplier);
    }

    @Inject(method = "baseTick", at = @At("HEAD"))
    private void twoh$updateLivingGravity(CallbackInfo callback) {
        Entity entity = (Entity) (Object) this;
        if (!(entity instanceof LivingEntity living) || !(entity.level() instanceof ServerLevel)) return;

        double multiplier = WorldRuleEnvironment.gravityMultiplier(entity);
        if (multiplier == 1.0 && !twoh$predictsGravity) return;
        if (multiplier == 0.0) entity.resetFallDistance();

        // Player-controlled travel uses vanilla client prediction and a synchronized gravity attribute.
        var attribute = living.getAttribute(Attributes.GRAVITY);
        if (attribute == null) return;
        var previous = attribute.getModifier(TWOH_PREDICTED_GRAVITY);
        twoh$predictsGravity = multiplier != 1.0
                && (entity instanceof ServerPlayer || living.getControllingPassenger() instanceof ServerPlayer);
        if (!twoh$predictsGravity) {
            if (previous != null) attribute.removeModifier(TWOH_PREDICTED_GRAVITY);
        } else if (previous == null || previous.amount() != multiplier - 1.0) {
            attribute.addOrUpdateTransientModifier(new AttributeModifier(
                    TWOH_PREDICTED_GRAVITY, multiplier - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    @Inject(method = "applyGravity", at = @At("HEAD"))
    private void twoh$dampUnguidedBullet(CallbackInfo callback) {
        Entity entity = (Entity) (Object) this;
        // Ordinary falling entities already have air drag. An unguided shulker bullet has none.
        if (entity instanceof ShulkerBullet && entity.level() instanceof ServerLevel
                && WorldRuleEnvironment.gravityMultiplier(entity) == 0.0) {
            entity.setDeltaMovement(entity.getDeltaMovement().scale(0.98));
        }
    }
}
