package rotp.addons.twoh.net;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** The holder's current foreign time effects, including the rate he shares during acceleration. */
public record TimeImmunityPayload(List<Effect> effects) implements CustomPacketPayload {
    public static final int MAX_EFFECTS = 64;
    public static final Type<TimeImmunityPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("time_immunity"));
    public static final TimeImmunityPayload EMPTY = new TimeImmunityPayload(List.of());

    public enum Kind { TIME_STOP, TIME_ERASE, TIME_ACCELERATION, SLOW, REWIND }

    public record Effect(Kind kind, String ownerName, float sharedRate) {
        public Effect {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(ownerName);
            if (!Float.isFinite(sharedRate) || sharedRate <= 0.0F) {
                throw new IllegalArgumentException("Invalid shared time rate");
            }
        }
    }

    private static final StreamCodec<FriendlyByteBuf, Effect> EFFECT_CODEC = StreamCodec.of(
            (buffer, effect) -> {
                buffer.writeEnum(effect.kind());
                buffer.writeUtf(effect.ownerName(), 256);
                buffer.writeFloat(effect.sharedRate());
            },
            buffer -> new Effect(buffer.readEnum(Kind.class), buffer.readUtf(256), buffer.readFloat()));

    public static final StreamCodec<FriendlyByteBuf, TimeImmunityPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.effects().size());
                payload.effects().forEach(effect -> EFFECT_CODEC.encode(buffer, effect));
            },
            buffer -> {
                int count = buffer.readVarInt();
                if (count < 0 || count > MAX_EFFECTS) {
                    throw new IllegalArgumentException("Invalid time immunity effect count");
                }
                List<Effect> effects = new ArrayList<>(count);
                for (int index = 0; index < count; index++) {
                    effects.add(EFFECT_CODEC.decode(buffer));
                }
                return new TimeImmunityPayload(effects);
            });

    public TimeImmunityPayload {
        effects = List.copyOf(effects);
        if (effects.size() > MAX_EFFECTS || effects.stream().anyMatch(effect -> effect.ownerName().length() > 256)) {
            throw new IllegalArgumentException("Time immunity display exceeds wire limits");
        }
    }

    @Override
    public Type<TimeImmunityPayload> type() {
        return TYPE;
    }
}
