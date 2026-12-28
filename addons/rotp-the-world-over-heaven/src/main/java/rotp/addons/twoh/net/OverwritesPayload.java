package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.StateOnSelf;

/** The states other users wrote on this player. */
public record OverwritesPayload(List<StateOnSelf> onSelf) implements CustomPacketPayload {
    public static final Type<OverwritesPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrites"));

    public static final StreamCodec<FriendlyByteBuf, OverwritesPayload> STREAM_CODEC = StreamCodec.composite(
            pagedList(STATE_ON_SELF), OverwritesPayload::onSelf,
            OverwritesPayload::new);

    public OverwritesPayload {
        onSelf = List.copyOf(onSelf);
    }

    @Override
    public Type<OverwritesPayload> type() {
        return TYPE;
    }
}
