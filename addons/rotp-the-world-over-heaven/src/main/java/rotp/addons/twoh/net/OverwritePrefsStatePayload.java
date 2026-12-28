package rotp.addons.twoh.net;

import java.util.Map;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;

public record OverwritePrefsStatePayload(boolean autoOvertime, boolean autoRealmOvertime, Map<HoldKey, Integer> holds)
        implements CustomPacketPayload {
    public static final Type<OverwritePrefsStatePayload> TYPE =
            new Type<>(TheWorldOverHeavenAddon.id("overwrite_prefs_state"));
    public static final StreamCodec<FriendlyByteBuf, OverwritePrefsStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, OverwritePrefsStatePayload::autoOvertime,
            ByteBufCodecs.BOOL, OverwritePrefsStatePayload::autoRealmOvertime,

            OverwriteInputCodecs.map(OverwriteWireCodecs.HOLD_KEY, OverwriteWireCodecs.INT,
                    OverwriteWireCodecs.MAX_DEFINITIONS + OverwriteWire.MAX_WORLD_RULES), OverwritePrefsStatePayload::holds,
            OverwritePrefsStatePayload::new);

    public OverwritePrefsStatePayload {
        holds = Map.copyOf(holds);
        if (holds.values().stream().anyMatch(seconds -> seconds <= 0)) {
            throw new IllegalArgumentException("Only positive hold preferences may be synchronized");
        }
    }

    public OverwritePrefsStatePayload(boolean autoOvertime, boolean autoRealmOvertime) {
        this(autoOvertime, autoRealmOvertime, Map.of());
    }

    @Override
    public Type<OverwritePrefsStatePayload> type() {
        return TYPE;
    }
}
