package rotp.addons.twoh.overwrite.position.mixin;

import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.PositionRestrictions;

@Mixin(ServerPlayer.class)
abstract class PositionServerPlayerMixin {
    @Inject(method = "teleportTo(DDD)V", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$checkDirectTeleport(double x, double y, double z, CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (!PositionRestrictions.canTeleport(self, self.level().dimension(), new Vec3(x, y, z))) {
            ci.cancel();
        }
    }

    @Inject(method = "teleportRelative", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$checkRelativeTeleport(double x, double y, double z, CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (!PositionRestrictions.canTeleport(self, self.level().dimension(), self.position().add(x, y, z))) {
            ci.cancel();
        }
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
            at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$checkLevelTeleport(ServerLevel level, double x, double y, double z,
            Set<RelativeMovement> relative, float yaw, float pitch, CallbackInfoReturnable<Boolean> cir) {
        if (!PositionRestrictions.canTeleport((ServerPlayer) (Object) this, level.dimension(), new Vec3(x, y, z))) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V",
            at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$checkServerTeleport(ServerLevel level, double x, double y, double z,
            float yaw, float pitch, CallbackInfo ci) {
        if (!PositionRestrictions.canTeleport((ServerPlayer) (Object) this, level.dimension(), new Vec3(x, y, z))) {
            ci.cancel();
        }
    }

    @Inject(method = "changeDimension", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$checkDimensionTransition(DimensionTransition transition, CallbackInfoReturnable<Entity> cir) {
        if (!PositionRestrictions.canTeleport((ServerPlayer) (Object) this, transition.newLevel().dimension(),
                transition.pos())) {
            cir.setReturnValue(null);
        }
    }
}
