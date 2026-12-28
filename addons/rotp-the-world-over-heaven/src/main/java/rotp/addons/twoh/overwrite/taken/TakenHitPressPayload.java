package rotp.addons.twoh.overwrite.taken;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The player let go on the hit just taken.
 *
 * @param id the {@link TakenHitView#id()} that they saw
 */
public record TakenHitPressPayload(int id) implements CustomPacketPayload {
    public static final Type<TakenHitPressPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("hit_taken_press"));
    public static final StreamCodec<ByteBuf, TakenHitPressPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(TakenHitPressPayload::new, TakenHitPressPayload::id);

    @Override
    public Type<TakenHitPressPayload> type() {
        return TYPE;
    }
}
