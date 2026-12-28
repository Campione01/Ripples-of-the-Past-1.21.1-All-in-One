package rotp.addons.mandom.mixin;

import java.util.Collection;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.mandom.MandomTransfers;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(LivingEntity.class)
abstract class LivingTransferMixin {
    // XP reaches take only after the pickup event accepts it, including Mending.
    // Mobs call take on a successful pickup. Foxes split the stack before reporting
    // its size, so a successful pickup can be reported with an amount of zero.
    @Inject(method = "take", at = @At("HEAD"))
    private void rotpMandom$taken(Entity source, int amount, CallbackInfo callback) {
        LivingEntity recipient = (LivingEntity) (Object) this;
        if (source instanceof ExperienceOrb || source instanceof ItemEntity && recipient instanceof Mob) {
            MandomTransfers.move(source, recipient);
        }
    }

    @Inject(method = "dropAllDeathLoot", at = @At("TAIL"))
    private void rotpMandom$deathDrops(ServerLevel level, DamageSource damage, CallbackInfo callback,
            @Local Collection<ItemEntity> drops) {
        if (MandomRewindService.recording(level)) {
            for (ItemEntity drop : drops) {
                MandomTransfers.dropped(this, drop);
            }
        }
    }

    @WrapOperation(method = "dropExperience", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ExperienceOrb;award("
                    + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"))
    private void rotpMandom$experience(ServerLevel level, Vec3 point, int amount, Operation<Void> award) {
        if (amount > 0 && MandomRewindService.recording(level)) {
            MandomTransfers.withOrigin(this, point, () -> award.call(level, point, amount));
        } else {
            award.call(level, point, amount);
        }
    }
}
