package rotp.addons.killerqueen.network;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Bites the Dust's fireballs (DESIGN 4.4): the blast on each one hit, the press's harmless fireball, a fated node's
 * cause visual and the settled scene node ({@code fated}).
 */
public record BtdBlastPayload(List<Vec3> places, float scale, boolean fated) implements CustomPacketPayload {
    public static final int MAX_PLACES = 256;

    public static final Type<BtdBlastPayload> TYPE = new Type<>(KillerQueenAddon.id("btd_blast"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdBlastPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public BtdBlastPayload decode(RegistryFriendlyByteBuf buffer) {
            int count = Math.min(buffer.readVarInt(), MAX_PLACES);
            List<Vec3> places = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                places.add(new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
            }
            return new BtdBlastPayload(places, buffer.readFloat(), buffer.readBoolean());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, BtdBlastPayload payload) {
            int count = Math.min(payload.places().size(), MAX_PLACES);
            buffer.writeVarInt(count);
            for (int index = 0; index < count; index++) {
                Vec3 place = payload.places().get(index);
                buffer.writeDouble(place.x);
                buffer.writeDouble(place.y);
                buffer.writeDouble(place.z);
            }
            buffer.writeFloat(payload.scale());
            buffer.writeBoolean(payload.fated());
        }
    };

    public BtdBlastPayload {
        places = List.copyOf(places);
    }

    public static void handle(BtdBlastPayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().blast(payload.places(), payload.scale(), payload.fated());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
