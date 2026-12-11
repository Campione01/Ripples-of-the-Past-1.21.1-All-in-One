package rotp.addons.twoh.net;

import java.util.List;
import java.util.Optional;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohAscensionRequirements.DiaryData;
import rotp.addons.twoh.TwohAscensionRequirements.Phrase;

/** The server's current diary conditions, sent only to the player using the diary. */
public record DiaryStatusPayload(InteractionHand hand, DiaryData data, boolean open) implements CustomPacketPayload {
    public static final Type<DiaryStatusPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("diary_status"));

    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Component>> OPTIONAL_COMPONENT =
            ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC);
    private static final StreamCodec<RegistryFriendlyByteBuf, Phrase> PHRASE = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, Phrase::advancement,
            ComponentSerialization.STREAM_CODEC, Phrase::title,
            ByteBufCodecs.BOOL, Phrase::complete,
            OPTIONAL_COMPONENT, Phrase::hint,
            Phrase::new);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Phrase>> PHRASES = PHRASE.apply(ByteBufCodecs.list());

    public static final StreamCodec<RegistryFriendlyByteBuf, DiaryStatusPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeEnum(payload.hand());
                buffer.writeBoolean(payload.open());
                var data = payload.data();
                buffer.writeBoolean(data.summonedWorld());
                OPTIONAL_COMPONENT.encode(buffer, data.friend());
                buffer.writeBoolean(data.souls());
                PHRASES.encode(buffer, data.phrases());
                buffer.writeBoolean(data.courage());
                buffer.writeBoolean(data.place());
                buffer.writeBoolean(data.star());
            },
            buffer -> {
                InteractionHand hand = buffer.readEnum(InteractionHand.class);
                boolean open = buffer.readBoolean();
                var data = new DiaryData(buffer.readBoolean(), OPTIONAL_COMPONENT.decode(buffer),
                        buffer.readBoolean(), PHRASES.decode(buffer), buffer.readBoolean(),
                        buffer.readBoolean(), buffer.readBoolean());
                return new DiaryStatusPayload(hand, data, open);
            });

    @Override
    public Type<DiaryStatusPayload> type() {
        return TYPE;
    }
}
