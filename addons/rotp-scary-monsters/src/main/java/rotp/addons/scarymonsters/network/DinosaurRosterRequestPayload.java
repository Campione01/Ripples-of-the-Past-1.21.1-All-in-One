package rotp.addons.scarymonsters.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;

/** The order panel asks for its user's roster again (its Refresh, and once a second while it is open). */
public record DinosaurRosterRequestPayload() implements CustomPacketPayload {
    public static final DinosaurRosterRequestPayload INSTANCE = new DinosaurRosterRequestPayload();
    public static final Type<DinosaurRosterRequestPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_roster_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurRosterRequestPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    public static void handle(DinosaurRosterRequestPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) DinosaurRosterPayload.send(player);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
