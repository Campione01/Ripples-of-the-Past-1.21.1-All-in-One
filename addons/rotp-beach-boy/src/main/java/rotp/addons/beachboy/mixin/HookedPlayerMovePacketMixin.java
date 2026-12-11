package rotp.addons.beachboy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.beachboy.util.BeachBoyStandUtil;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class HookedPlayerMovePacketMixin {
    @Shadow public ServerPlayer player;
    @Shadow private Entity lastVehicle;

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"),
            require = 1, allow = 1)
    private boolean rotpBeachBoy$keepHookedLookOnly(ServerGamePacketListenerImpl listener,
            Operation<Boolean> original, ServerboundMovePlayerPacket packet) {
        boolean awaiting = original.call(listener);
        if (awaiting || !BeachBoyStandUtil.isRemotePuppeted(player)) {
            return awaiting;
        }
        float yaw = Mth.wrapDegrees(packet.getYRot(player.getYRot()));
        player.setYRot(yaw);
        player.setXRot(Mth.wrapDegrees(packet.getXRot(player.getXRot())));
        player.setYHeadRot(yaw);
        return true;
    }

    @WrapOperation(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"),
            require = 1, allow = 1)
    private boolean rotpBeachBoy$holdHookedVehicle(ServerGamePacketListenerImpl listener, Operation<Boolean> original) {
        boolean awaiting = original.call(listener);
        if (awaiting || !BeachBoyStandUtil.isRemotePuppeted(player)) {
            return awaiting;
        }
        Entity vehicle = player.getRootVehicle();
        if (vehicle != player && vehicle == lastVehicle && vehicle.getControllingPassenger() == player) {
            listener.send(new ClientboundMoveVehiclePacket(vehicle));
        }
        return true;
    }
}
