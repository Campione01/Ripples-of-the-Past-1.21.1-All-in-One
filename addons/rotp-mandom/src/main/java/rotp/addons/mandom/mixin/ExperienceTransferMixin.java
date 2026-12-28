package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;

@Mixin(ExperienceOrb.class)
abstract class ExperienceTransferMixin {
    @Inject(method = "merge", at = @At("RETURN"))
    private void rotpMandom$merged(ExperienceOrb source, CallbackInfo callback) {
        MandomTransfers.move(source, this);
    }

    // New awards can increment an existing orb without adding another entity.
    @Inject(method = "tryMergeToExisting", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/world/entity/ExperienceOrb;count:I", shift = At.Shift.AFTER))
    private static void rotpMandom$increment(ServerLevel level, Vec3 point, int amount,
            CallbackInfoReturnable<Boolean> result, @Local ExperienceOrb recipient) {
        MandomTransfers.received(point, recipient);
    }

    @WrapOperation(method = "award", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean rotpMandom$created(ServerLevel level, Entity entity, Operation<Boolean> add,
            ServerLevel world, Vec3 point) {
        boolean added = add.call(level, entity);
        if (added) {
            MandomTransfers.received(point, entity);
        }
        return added;
    }
}
