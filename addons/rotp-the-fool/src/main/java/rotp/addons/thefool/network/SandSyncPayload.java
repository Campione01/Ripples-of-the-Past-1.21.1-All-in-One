package rotp.addons.thefool.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.sand.ClientSandState;

/** The owner's own sand snapshot (donor SandSyncPacket), sent only to that player. */
public record SandSyncPayload(int reservoir, int reservoirMax, int inventoryBlocks, int worldBlocks, int unitsPerBlock,
        boolean gliding, boolean glideImproved, boolean armorActive, int armorTicks) implements CustomPacketPayload {
    public static final Type<SandSyncPayload> TYPE = new Type<>(TheFoolAddon.id("sand_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SandSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> msg.write(buf), SandSyncPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(reservoir);
        buf.writeVarInt(reservoirMax);
        buf.writeVarInt(inventoryBlocks);
        buf.writeVarInt(worldBlocks);
        buf.writeVarInt(unitsPerBlock);
        buf.writeBoolean(gliding);
        buf.writeBoolean(glideImproved);
        buf.writeBoolean(armorActive);
        buf.writeVarInt(armorTicks);
    }

    private static SandSyncPayload read(RegistryFriendlyByteBuf buf) {
        return new SandSyncPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt());
    }

    public static void handle(SandSyncPayload msg, IPayloadContext context) {
        ClientSandState.reservoir = msg.reservoir;
        ClientSandState.reservoirMax = msg.reservoirMax;
        ClientSandState.inventoryBlocks = msg.inventoryBlocks;
        ClientSandState.worldBlocks = msg.worldBlocks;
        ClientSandState.unitsPerBlock = msg.unitsPerBlock;
        ClientSandState.gliding = msg.gliding;
        ClientSandState.glideImproved = msg.glideImproved;
        ClientSandState.armorActive = msg.armorActive;
        ClientSandState.armorTicks = msg.armorTicks;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
