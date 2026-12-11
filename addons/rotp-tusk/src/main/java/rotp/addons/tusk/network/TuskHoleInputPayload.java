package rotp.addons.tusk.network;

import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;

public record TuskHoleInputPayload(Vec3 motion, Direction normal, Vec3 look, boolean warp, boolean cancel)
        implements CustomPacketPayload {
    public static final Type<TuskHoleInputPayload> TYPE = new Type<>(TuskAddon.id("tusk_hole_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskHoleInputPayload> STREAM_CODEC =
            StreamCodec.ofMember(TuskHoleInputPayload::encode, TuskHoleInputPayload::decode);

    private void encode(RegistryFriendlyByteBuf buffer) {
        writeVector(buffer, motion);
        buffer.writeEnum(normal);
        writeVector(buffer, look);
        buffer.writeBoolean(warp);
        buffer.writeBoolean(cancel);
    }

    private static TuskHoleInputPayload decode(RegistryFriendlyByteBuf buffer) {
        return new TuskHoleInputPayload(readVector(buffer), buffer.readEnum(Direction.class),
                readVector(buffer), buffer.readBoolean(), buffer.readBoolean());
    }

    private static void writeVector(RegistryFriendlyByteBuf buffer, Vec3 vector) {
        buffer.writeFloat((float) vector.x);
        buffer.writeFloat((float) vector.y);
        buffer.writeFloat((float) vector.z);
    }

    private static Vec3 readVector(RegistryFriendlyByteBuf buffer) {
        return new Vec3(buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
    }

    public static void handle(TuskHoleInputPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && TuskAddon.isTuskUser(player)) {
            TuskAddon.state(player).holes().input(payload.motion, payload.normal, payload.look, payload.warp, payload.cancel);
        }
    }

    @Override
    public Type<TuskHoleInputPayload> type() {
        return TYPE;
    }
}
