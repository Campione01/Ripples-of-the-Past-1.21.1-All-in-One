package rotp.addons.heavensdoor.item;

import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

public record PageData(
        UUID targetUuid,
        UUID creatorUuid,
        ResourceLocation dimension,
        long generation,
        Component targetDisplayName) {
    public static final int MAX_TARGET_NAME_LENGTH = 128;
    private static final int MAX_TARGET_NAME_JSON_LENGTH = 4096;
    // The legacy UTF length prefix cannot be negative.
    private static final int COMPONENT_NAME_MARKER = -1;

    private static final Codec<String> LEGACY_NAME_CODEC = Codec.string(0, MAX_TARGET_NAME_LENGTH);
    private static final Codec<Component> TARGET_NAME_CODEC = new Codec<>() {
        @Override
        public <T> DataResult<Pair<Component, T>> decode(DynamicOps<T> ops, T input) {
            return checkNameSize(ops, input).flatMap(value -> ComponentSerialization.CODEC.decode(ops, value));
        }

        @Override
        public <T> DataResult<T> encode(Component input, DynamicOps<T> ops, T prefix) {
            String literal = legacyLiteral(input);
            if (literal != null) {
                return LEGACY_NAME_CODEC.encode(literal, ops, prefix);
            }
            return ComponentSerialization.CODEC.encode(input, ops, prefix).flatMap(value -> checkNameSize(ops, value));
        }
    };

    public static final Codec<PageData> CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    UUIDUtil.CODEC.fieldOf("target")
                            .forGetter(PageData::targetUuid),
                    UUIDUtil.CODEC.fieldOf("creator")
                            .forGetter(PageData::creatorUuid),
                    ResourceLocation.CODEC.fieldOf("dimension")
                            .forGetter(PageData::dimension),
                    Codec.LONG.validate(value -> value > 0L
                                    ? DataResult.success(value)
                                    : DataResult.error(() ->
                                            "generation must be positive"))
                            .fieldOf("generation")
                            .forGetter(PageData::generation),
                    TARGET_NAME_CODEC.fieldOf("target_name")
                            .forGetter(PageData::targetDisplayName))
                    .apply(instance, PageData::new));

    public static final StreamCodec<
            RegistryFriendlyByteBuf, PageData> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public PageData decode(
                        RegistryFriendlyByteBuf buffer) {
                    return new PageData(
                            buffer.readUUID(),
                            buffer.readUUID(),
                            buffer.readResourceLocation(),
                            buffer.readVarLong(),
                            readTargetName(buffer));
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        PageData data) {
                    buffer.writeUUID(data.targetUuid());
                    buffer.writeUUID(data.creatorUuid());
                    buffer.writeResourceLocation(data.dimension());
                    buffer.writeVarLong(data.generation());
                    writeTargetName(buffer, data.targetDisplayName());
                }
            };

    public PageData {
        if (targetUuid == null
                || creatorUuid == null
                || dimension == null
                || generation <= 0L) {
            throw new IllegalArgumentException(
                    "Heaven's Door page data is incomplete");
        }
        targetDisplayName = targetDisplayName != null ? targetDisplayName : Component.empty();
    }

    // Plain-text view retained for the add-on smoke harness.
    public String targetName() {
        return targetDisplayName.getString(MAX_TARGET_NAME_LENGTH);
    }

    static Component boundedTargetName(Component name, Component fallback, HolderLookup.Provider registries) {
        var ops = registries.createSerializationContext(JsonOps.INSTANCE);
        return TARGET_NAME_CODEC.encodeStart(ops, name).result().isPresent() ? name : fallback;
    }

    private static <T> DataResult<T> checkNameSize(DynamicOps<T> ops, T value) {
        JsonElement json = ops.convertTo(JsonOps.INSTANCE, value);
        return json.toString().length() <= MAX_TARGET_NAME_JSON_LENGTH
                && (!json.isJsonPrimitive() || json.getAsString().length() <= MAX_TARGET_NAME_LENGTH)
                ? DataResult.success(value)
                : DataResult.error(() -> "Heaven's Door target name exceeds its serialized length limit");
    }

    private static Component readTargetName(RegistryFriendlyByteBuf buffer) {
        int start = buffer.readerIndex();
        if (buffer.readVarInt() != COMPONENT_NAME_MARKER) {
            buffer.readerIndex(start);
            return Component.literal(buffer.readUtf(MAX_TARGET_NAME_LENGTH));
        }
        var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        String encoded = buffer.readUtf(MAX_TARGET_NAME_JSON_LENGTH);
        return TARGET_NAME_CODEC.parse(ops, JsonParser.parseString(encoded)).getOrThrow(DecoderException::new);
    }

    private static void writeTargetName(RegistryFriendlyByteBuf buffer, Component name) {
        String literal = legacyLiteral(name);
        if (literal != null) {
            buffer.writeUtf(literal, MAX_TARGET_NAME_LENGTH);
            return;
        }
        var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        String encoded = TARGET_NAME_CODEC.encodeStart(ops, name).map(JsonElement::toString)
                .getOrThrow(EncoderException::new);
        buffer.writeVarInt(COMPONENT_NAME_MARKER);
        buffer.writeUtf(encoded, MAX_TARGET_NAME_JSON_LENGTH);
    }

    private static String legacyLiteral(Component name) {
        String literal = name.tryCollapseToString();
        return literal != null && literal.length() <= MAX_TARGET_NAME_LENGTH ? literal : null;
    }
}
