package rotp.addons.pearljam.food;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

public record PearlJamDishData(
        UUID chefUuid,
        Component chefName,
        @Nullable
        UUID intendedConsumerUuid,
        Component intendedConsumerName,
        PearlJamDishKind kind,
        PearlJamTreatment treatment,
        int potency) {
    public static final int MIN_POTENCY = 1;
    public static final int MAX_POTENCY = 3;
    public static final int MAX_NAME_LENGTH = 64;
    private static final int MAX_SERIALIZED_NAME_LENGTH = 2048;
    // A legacy name has at most 192 UTF-8 bytes, so its length cannot start with 0xff.
    private static final int STRUCTURED_NAME_MARKER = 0xff;
    private static final Codec<Component> WIRE_NAME_CODEC =
            ComponentSerialization.flatCodec(MAX_SERIALIZED_NAME_LENGTH);

    public static final Codec<PearlJamDishData> CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    UUIDUtil.CODEC.fieldOf("chef")
                            .forGetter(PearlJamDishData::chefUuid),
                    ComponentSerialization.CODEC.optionalFieldOf("chef_name", Component.empty())
                            .forGetter(PearlJamDishData::chefName),
                    UUIDUtil.CODEC.optionalFieldOf("consumer")
                            .forGetter(
                                    data -> Optional.ofNullable(
                                            data.intendedConsumerUuid())),
                    ComponentSerialization.CODEC.optionalFieldOf("consumer_name", Component.empty())
                            .forGetter(
                                    PearlJamDishData::intendedConsumerName),
                    PearlJamDishKind.CODEC.fieldOf("kind")
                            .forGetter(PearlJamDishData::kind),
                    PearlJamTreatment.CODEC
                            .optionalFieldOf(
                                    "treatment",
                                    PearlJamTreatment.NONE)
                            .forGetter(PearlJamDishData::treatment),
                    Codec.INT.fieldOf("potency")
                            .forGetter(PearlJamDishData::potency))
                    .apply(instance, (
                            chef,
                            chefName,
                            consumer,
                            consumerName,
                            kind,
                            treatment,
                            potency) -> new PearlJamDishData(
                                    chef,
                                    chefName,
                                    consumer.orElse(null),
                                    consumerName,
                                    kind,
                                    treatment,
                                    potency)));

    public static final StreamCodec<
            RegistryFriendlyByteBuf, PearlJamDishData> STREAM_CODEC =
            StreamCodec.ofMember(
                    PearlJamDishData::encode,
                    PearlJamDishData::decode);

    public PearlJamDishData {
        Objects.requireNonNull(
                chefUuid, "Pearl Jam chef UUID must not be null");
        chefName = boundedName(chefName);
        intendedConsumerName = boundedName(intendedConsumerName);
        kind = Objects.requireNonNullElse(
                kind, PearlJamDishKind.INJECTED);
        treatment = Objects.requireNonNullElse(
                treatment, PearlJamTreatment.NONE);
        if (kind == PearlJamDishKind.POISONED) {
            intendedConsumerUuid = null;
            intendedConsumerName = Component.empty();
            treatment = PearlJamTreatment.NONE;
        }
        potency = Mth.clamp(
                potency, MIN_POTENCY, MAX_POTENCY);
    }

    public PearlJamDishData(
            UUID chefUuid, String chefName, @Nullable UUID intendedConsumerUuid, String intendedConsumerName,
            PearlJamDishKind kind, PearlJamTreatment treatment, int potency) {
        this(chefUuid, literalName(chefName), intendedConsumerUuid, literalName(intendedConsumerName),
                kind, treatment, potency);
    }

    public boolean isIntendedFor(UUID consumerUuid) {
        return kind == PearlJamDishKind.POISONED
                || intendedConsumerUuid != null
                        && intendedConsumerUuid.equals(consumerUuid);
    }

    public boolean hasVisibleChef() {
        return !isBlank(chefName);
    }

    private static boolean isBlank(Component name) {
        return name.getContents() instanceof PlainTextContents literal && literal.text().isBlank()
                && name.getSiblings().stream().allMatch(PearlJamDishData::isBlank);
    }

    private static MutableComponent literalName(@Nullable String name) {
        if (name == null) {
            return Component.empty();
        }
        int end = Math.min(name.length(), MAX_NAME_LENGTH);
        if (end < name.length() && Character.isSurrogatePair(name.charAt(end - 1), name.charAt(end))) {
            end--;
        }
        return Component.literal(name.substring(0, end));
    }

    private static Component boundedName(@Nullable Component name) {
        if (name == null) {
            return Component.empty();
        }
        String plain = name.tryCollapseToString();
        if (plain != null) {
            return literalName(plain);
        }
        Component candidate = name;
        if (name.getContents() instanceof PlainTextContents literal && name.getSiblings().isEmpty()
                && literal.text().length() > MAX_NAME_LENGTH) {
            candidate = literalName(literal.text()).withStyle(name.getStyle());
        }
        return WIRE_NAME_CODEC.encodeStart(JsonOps.INSTANCE, candidate)
                .flatMap(encoded -> WIRE_NAME_CODEC.parse(JsonOps.INSTANCE, encoded))
                .result().orElseGet(() -> fallbackName(name));
    }

    private static Component fallbackName(Component name) {
        if (name.getContents() instanceof TranslatableContents translation
                && translation.getKey().length() <= MAX_NAME_LENGTH) {
            return Component.translatable(translation.getKey());
        }
        return literalName(name.getString(MAX_NAME_LENGTH));
    }

    private static void writeName(RegistryFriendlyByteBuf buffer, Component name) {
        String plain = name.tryCollapseToString();
        if (plain != null) {
            buffer.writeUtf(plain, MAX_NAME_LENGTH);
            return;
        }
        String encoded = WIRE_NAME_CODEC.encodeStart(JsonOps.INSTANCE, name)
                .getOrThrow(EncoderException::new).getAsString();
        buffer.writeByte(STRUCTURED_NAME_MARKER);
        buffer.writeUtf(encoded, MAX_SERIALIZED_NAME_LENGTH);
    }

    private static Component readName(RegistryFriendlyByteBuf buffer) {
        if (buffer.getUnsignedByte(buffer.readerIndex()) != STRUCTURED_NAME_MARKER) {
            return Component.literal(buffer.readUtf(MAX_NAME_LENGTH));
        }
        buffer.readUnsignedByte();
        return WIRE_NAME_CODEC.parse(JsonOps.INSTANCE, new JsonPrimitive(buffer.readUtf(MAX_SERIALIZED_NAME_LENGTH)))
                .getOrThrow(DecoderException::new);
    }

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(chefUuid);
        writeName(buffer, chefName);
        buffer.writeBoolean(intendedConsumerUuid != null);
        if (intendedConsumerUuid != null) {
            buffer.writeUUID(intendedConsumerUuid);
        }
        writeName(buffer, intendedConsumerName);
        buffer.writeVarInt(kind.ordinal());
        buffer.writeVarInt(treatment.ordinal());
        buffer.writeVarInt(potency);
    }

    private static PearlJamDishData decode(
            RegistryFriendlyByteBuf buffer) {
        return new PearlJamDishData(
                buffer.readUUID(),
                readName(buffer),
                buffer.readBoolean() ? buffer.readUUID() : null,
                readName(buffer),
                PearlJamDishKind.byId(buffer.readVarInt()),
                PearlJamTreatment.byId(buffer.readVarInt()),
                buffer.readVarInt());
    }
}
