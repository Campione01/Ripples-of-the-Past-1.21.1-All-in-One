package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record OverwritePrefsStatePayload(boolean autoOvertime, boolean autoRealmOvertime,
        boolean realmPermanent) implements CustomPacketPayload {
    public static final Type<OverwritePrefsStatePayload> TYPE =
            new Type<>(TheWorldOverHeavenAddon.id("overwrite_prefs_state"));
    public static final StreamCodec<FriendlyByteBuf, OverwritePrefsStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, OverwritePrefsStatePayload::autoOvertime,
            ByteBufCodecs.BOOL, OverwritePrefsStatePayload::autoRealmOvertime,
            ByteBufCodecs.BOOL, OverwritePrefsStatePayload::realmPermanent,
            OverwritePrefsStatePayload::new);

    @Override
    public Type<OverwritePrefsStatePayload> type() {
        return TYPE;
    }
}
