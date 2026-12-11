package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** The saved choice and its current server-side limits for the recipient. */
public record RealmRadiusPayload(int preferredRadius, int maxRadius, int absorbedParts, int minRadius)
        implements CustomPacketPayload {
    public static final Type<RealmRadiusPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("realm_radius"));
    public static final StreamCodec<FriendlyByteBuf, RealmRadiusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RealmRadiusPayload::preferredRadius,
            ByteBufCodecs.VAR_INT, RealmRadiusPayload::maxRadius,
            ByteBufCodecs.VAR_INT, RealmRadiusPayload::absorbedParts,
            ByteBufCodecs.VAR_INT, RealmRadiusPayload::minRadius,
            RealmRadiusPayload::new);

    @Override
    public Type<RealmRadiusPayload> type() {
        return TYPE;
    }

    public record SetPreference(int preferredRadius) implements CustomPacketPayload {
        public static final Type<SetPreference> TYPE = new Type<>(TheWorldOverHeavenAddon.id("realm_radius_set"));
        public static final StreamCodec<FriendlyByteBuf, SetPreference> STREAM_CODEC =
                StreamCodec.ofMember((payload, buffer) -> buffer.writeVarInt(payload.preferredRadius()),
                        buffer -> new SetPreference(buffer.readVarInt()));

        @Override
        public Type<SetPreference> type() {
            return TYPE;
        }
    }
}