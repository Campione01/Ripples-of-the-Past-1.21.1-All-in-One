package rotp.addons.maidinheaven.network;

import java.util.Optional;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;

import rotp.addons.maidinheaven.MaidInHeavenAddon;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: this maid just extracted her owner's Stand; the client shows (and may voice) her monologue. */
public record MihMonologuePayload(int maidId, Component maidName) implements CustomPacketPayload {
    private static final int MAX_NAME_JSON_LENGTH = 1024;
    private static final int MAX_LITERAL_FALLBACK_LENGTH = 64;
    private static final Component DEFAULT_MAID_NAME = Component.translatable("entity.touhou_little_maid.maid");
    private static final StreamCodec<ByteBuf, String> NAME_JSON = ByteBufCodecs.stringUtf8(MAX_NAME_JSON_LENGTH);
    private static final StreamCodec<RegistryFriendlyByteBuf, Component> NAME_CODEC = StreamCodec.of(
            (buffer, name) -> {
                var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
                String json = boundedJson(name, ops)
                        .or(() -> boundedJson(compactName(name), ops))
                        .or(() -> boundedJson(DEFAULT_MAID_NAME, ops))
                        .orElseThrow(() -> new EncoderException("Could not encode the maid's default name"));
                NAME_JSON.encode(buffer, json);
            },
            buffer -> {
                var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
                return ComponentSerialization.CODEC.parse(ops, JsonParser.parseString(NAME_JSON.decode(buffer)))
                        .getOrThrow(DecoderException::new);
            });

    public static final Type<MihMonologuePayload> TYPE = new Type<>(MaidInHeavenAddon.id("monologue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MihMonologuePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MihMonologuePayload::maidId,
            NAME_CODEC, MihMonologuePayload::maidName,
            MihMonologuePayload::new);

    private static Optional<String> boundedJson(Component name, DynamicOps<JsonElement> ops) {
        return ComponentSerialization.CODEC.encodeStart(ops, name).result()
                .map(JsonElement::toString)
                .filter(json -> json.length() <= MAX_NAME_JSON_LENGTH);
    }

    private static Component compactName(Component name) {
        if (name.getContents() instanceof PlainTextContents literal && !literal.text().isEmpty()) {
            String text = literal.text();
            int length = Math.min(MAX_LITERAL_FALLBACK_LENGTH, text.codePointCount(0, text.length()));
            return Component.literal(text.substring(0, text.offsetByCodePoints(0, length)));
        }
        Component compact = name.plainCopy();
        return compact.getContents() == PlainTextContents.EMPTY ? DEFAULT_MAID_NAME : compact;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
