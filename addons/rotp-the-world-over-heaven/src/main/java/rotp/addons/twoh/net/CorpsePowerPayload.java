package rotp.addons.twoh.net;

import java.util.Set;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record CorpsePowerPayload(int parts, boolean fullPower, int partMask) implements CustomPacketPayload {
    public static final int LEFT_EYE = 1 << 1;
    public static final int RIGHT_ARM = 1 << 5;
    public static final int RIGHT_EYE = 1 << 9;
    public static final int ALL_PARTS_MASK = (1 << CorpsePower.PART_COUNT) - 1;

    public static final Type<CorpsePowerPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("corpse_power"));
    public static final StreamCodec<FriendlyByteBuf, CorpsePowerPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CorpsePowerPayload::parts,
            ByteBufCodecs.BOOL, CorpsePowerPayload::fullPower,
            ByteBufCodecs.VAR_INT, CorpsePowerPayload::partMask,
            CorpsePowerPayload::new);

    public CorpsePowerPayload(int parts, boolean fullPower) {
        this(parts, fullPower, 0);
    }

    public static int maskOf(Set<ResourceLocation> parts) {
        int mask = 0;
        for (int bit = 0; bit < CorpsePower.PART_COUNT; bit++) {
            if (parts.contains(CorpsePower.PART_IDS.get(bit))) {
                mask |= 1 << bit;
            }
        }
        return mask;
    }

    @Override
    public Type<CorpsePowerPayload> type() {
        return TYPE;
    }
}
