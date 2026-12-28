package rotp.addons.emperor.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.emperor.EmperorAddon;

public record EmperorPilotInput(int bulletId, float yaw, float pitch, boolean exit) implements CustomPacketPayload {
    public static final Type<EmperorPilotInput> TYPE = new Type<>(EmperorAddon.id("pilot_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EmperorPilotInput> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EmperorPilotInput::bulletId,
            ByteBufCodecs.FLOAT, EmperorPilotInput::yaw,
            ByteBufCodecs.FLOAT, EmperorPilotInput::pitch,
            ByteBufCodecs.BOOL, EmperorPilotInput::exit,
            EmperorPilotInput::new);

    public static void handle(EmperorPilotInput input, IPayloadContext context) {
        input.apply(context.player());
    }

    public void apply(Player sender) {
        EmperorAddon.modeState(sender).flight().input(sender, bulletId, yaw, pitch, exit);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
