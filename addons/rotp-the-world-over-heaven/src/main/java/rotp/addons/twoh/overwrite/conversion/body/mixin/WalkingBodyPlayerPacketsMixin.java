package rotp.addons.twoh.overwrite.conversion.body.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.overwrite.conversion.ConversionSettling;
import rotp.addons.twoh.overwrite.conversion.body.BodyFooting;
import rotp.addons.twoh.overwrite.conversion.body.BodyMining;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class WalkingBodyPlayerPacketsMixin {
    @Shadow public ServerPlayer player;

    /** His settled block must not stand in his way when the game looks at his step. */
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V"))
    private void twoh$leavesItsCell(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        WalkingForm form = WalkingForms.of(player);
        if (form != null && form.settled() != null && !WalkingBody.isAt(form.settled(), packet.getX(player.getX()),
                packet.getY(player.getY()), packet.getZ(player.getZ()))) ConversionSettling.liftOff(player);
    }

    /** Who stands on a walking block is not thrown out for flying. */
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientIsFloating:Z"))
    private void twoh$standsOnWalkingBlock(ServerGamePacketListenerImpl listener, boolean floating, Operation<Void> original) {
        original.call(listener, floating && !BodyFooting.isBeside(player));
    }

    /** A walking box is opened from as far away as one of the world. */
    @WrapOperation(method = "handleInteract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithEntity(Lnet/minecraft/world/phys/AABB;D)Z"))
    private boolean twoh$reachesWalkingBlock(ServerPlayer player, AABB box, double slack, Operation<Boolean> original, @Local Entity entity) {
        if (original.call(player, box, slack)) return true;
        WalkingBody body = Walkers.bodyOf(entity);
        return body != null && BodyMining.isInReach(player, body);
    }
}
