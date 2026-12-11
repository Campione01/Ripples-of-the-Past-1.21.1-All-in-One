package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.ShootTongue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.relations.MorphBrainRelations;

@Mixin(ShootTongue.class)
abstract class MorphFrogTongueMixin {
    @WrapOperation(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/animal/frog/Frog;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/frog/Frog;canEat(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean twoh$allowSmallMorphPrey(LivingEntity prey, Operation<Boolean> original, @Local(argsOnly = true) Frog frog) {
        return original.call(prey) || prey instanceof ServerPlayer player && MorphBrainRelations.isFrogPrey(frog, player);
    }

    @WrapOperation(method = "tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/animal/frog/Frog;J)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void twoh$syncTonguePull(LivingEntity prey, Vec3 velocity, Operation<Void> original) {
        original.call(prey, velocity);
        if (prey instanceof ServerPlayer) {
            // The player's own connection receives velocity through the vanilla hurtMarked path.
            prey.hurtMarked = true;
        }
    }

    @WrapOperation(method = "eatEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V"))
    private void twoh$preservePlayerDeathLifecycle(Entity prey, Entity.RemovalReason reason, Operation<Void> original) {
        if (!(prey instanceof Player)) {
            original.call(prey, reason);
        }
    }
}
