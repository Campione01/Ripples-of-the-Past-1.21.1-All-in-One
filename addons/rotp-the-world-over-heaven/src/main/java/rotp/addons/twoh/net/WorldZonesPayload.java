package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.*;


public record WorldZonesPayload(List<WorldZone> zones, long catalogRevision) implements CustomPacketPayload {
    public static final Type<WorldZonesPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("world_zones"));

    public static final StreamCodec<FriendlyByteBuf, WorldZonesPayload> STREAM_CODEC = StreamCodec.composite(
            pagedList(WORLD_ZONE), WorldZonesPayload::zones,
            LONG, WorldZonesPayload::catalogRevision,
            WorldZonesPayload::new);

    public WorldZonesPayload {
        zones = List.copyOf(zones);
    }

    public WorldZonesPayload(List<WorldZone> zones) {
        this(zones, 0);
    }

    @Override
    public Type<WorldZonesPayload> type() {
        return TYPE;
    }
}
