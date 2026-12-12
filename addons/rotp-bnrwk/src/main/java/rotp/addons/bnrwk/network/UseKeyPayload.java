package rotp.addons.bnrwk.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.bnrwk.ArmedItems;
import rotp.addons.bnrwk.BnrwkAddon;
import rotp.addons.bnrwk.entity.ClockBombEntity;

/** Use-key transitions for clock pins, with the sender supplied by the connection. */
public record UseKeyPayload(boolean down) implements CustomPacketPayload {
    public static final Type<UseKeyPayload> TYPE = new Type<>(BnrwkAddon.id("use_key"));
    public static final StreamCodec<ByteBuf, UseKeyPayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(UseKeyPayload::new, UseKeyPayload::down);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(UseKeyPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer sender) {
            UseKeyTracker.set(sender.getUUID(), payload.down() && canStartOnServer(sender));
        }
    }

    public static boolean hasContext(Player player) {
        return player.isAlive() && !player.isSpectator()
                && (ArmedItems.isArmed(player.getMainHandItem()) || ArmedItems.isArmed(player.getOffhandItem())
                        || ClockBombEntity.hasUseKeyContext(player));
    }

    private static boolean canStartOnServer(ServerPlayer player) {
        if (hasContext(player)) {
            return true;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return false;
        }
        // A press can reach the server before the vanilla hotbar selection. Only the equipped stack's fuse can pause.
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (ArmedItems.isArmed(inventory.getItem(slot))) {
                return true;
            }
        }
        return false;
    }
}
