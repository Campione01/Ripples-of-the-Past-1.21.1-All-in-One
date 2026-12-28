package rotp.addons.twoh.overwrite.taken;

import java.util.Optional;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/**
 * The blow on offer in the player's words. The points are what it took and what would come back now. A paused one waits
 * with the body in stopped time.
 *
 * @param id a new number for every blow
 * @param hits the hits that landed as this one blow
 * @param price souls for the write as things stand now
 * @param ticksLeft of the {@code windowTicks} in which it can be taken back
 * @param who the attacker, or nobody
 * @param what the move, the thing that struck, the effect, or the sort of damage
 */
public record TakenHitView(int id, int hits, float taken, float back, long price, int ticksLeft, int windowTicks,
        boolean paused, HitKind kind, Optional<Component> who, Component what) {
    static final StreamCodec<RegistryFriendlyByteBuf, TakenHitView> STREAM_CODEC = StreamCodec.of((buffer, view) -> {
        buffer.writeVarInt(view.id()).writeVarInt(view.hits());
        buffer.writeFloat(view.taken()).writeFloat(view.back());
        buffer.writeVarLong(view.price()).writeVarInt(view.ticksLeft()).writeVarInt(view.windowTicks());
        buffer.writeBoolean(view.paused());
        NeoForgeStreamCodecs.enumCodec(HitKind.class).encode(buffer, view.kind());
        ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC).encode(buffer, view.who());
        ComponentSerialization.STREAM_CODEC.encode(buffer, view.what());
    }, buffer -> new TakenHitView(buffer.readVarInt(), buffer.readVarInt(), buffer.readFloat(), buffer.readFloat(),
            buffer.readVarLong(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(),
            NeoForgeStreamCodecs.<RegistryFriendlyByteBuf, HitKind>enumCodec(HitKind.class).decode(buffer),
            ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC).decode(buffer),
            ComponentSerialization.STREAM_CODEC.decode(buffer)));

    /** Whether a viewer who counts the ticks down on their own needs this one after having got the other. */
    boolean differs(TakenHitView sent, int ticksSince) {
        int expected = sent.paused() ? sent.ticksLeft() : Math.max(0, sent.ticksLeft() - ticksSince);
        return id != sent.id() || hits != sent.hits() || taken != sent.taken() || back != sent.back() || price != sent.price()
                || paused != sent.paused() || ticksLeft != expected;
    }
}
