package rotp.addons.frosttraveler.item;

import java.util.Optional;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.component.ResolvableProfile;

public record DisguiseData(
        UUID ownerUuid,
        Optional<ResourceLocation> targetType,
        Optional<UUID> targetUuid,
        String playerName,
        Optional<Component> targetDisplayName,
        boolean hostile,
        Optional<ResolvableProfile> capturedProfile) {
    private static final int MAX_DISPLAY_NAME_JSON_LENGTH = 4096;
    private static final int MAX_PLAYER_NAME_LENGTH = 256;

    public static final Codec<DisguiseData> CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    UUIDUtil.CODEC.fieldOf("owner")
                            .forGetter(DisguiseData::ownerUuid),
                    ResourceLocation.CODEC.optionalFieldOf("target_type")
                            .forGetter(DisguiseData::targetType),
                    UUIDUtil.CODEC.optionalFieldOf("target_uuid")
                            .forGetter(DisguiseData::targetUuid),
                    Codec.STRING.optionalFieldOf("target_name", "")
                            .forGetter(data -> ""),
                    Codec.STRING.optionalFieldOf("player_name", "")
                            .forGetter(DisguiseData::playerName),
                    ComponentSerialization.CODEC.optionalFieldOf("target_display_name")
                            .forGetter(DisguiseData::targetDisplayName),
                    Codec.BOOL.optionalFieldOf("hostile", false)
                            .forGetter(DisguiseData::hostile),
                    ResolvableProfile.CODEC.optionalFieldOf("captured_profile")
                            .forGetter(DisguiseData::capturedProfile))
                    .apply(instance, DisguiseData::fromSaved));

    public static final StreamCodec<
            RegistryFriendlyByteBuf, DisguiseData> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public DisguiseData decode(
                        RegistryFriendlyByteBuf buffer) {
                    UUID owner = buffer.readUUID();
                    Optional<ResourceLocation> type =
                            buffer.readBoolean()
                                    ? Optional.of(
                                            buffer.readResourceLocation())
                                    : Optional.empty();
                    Optional<UUID> uuid = buffer.readBoolean()
                            ? Optional.of(buffer.readUUID())
                            : Optional.empty();
                    return new DisguiseData(
                            owner,
                            type,
                            uuid,
                            buffer.readUtf(MAX_PLAYER_NAME_LENGTH),
                            buffer.readBoolean()
                                    ? Optional.of(readDisplayName(buffer))
                                    : Optional.empty(),
                            buffer.readBoolean(),
                            buffer.readBoolean()
                                    ? Optional.of(ResolvableProfile.STREAM_CODEC.decode(buffer))
                                    : Optional.empty());
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        DisguiseData data) {
                    buffer.writeUUID(data.ownerUuid());
                    buffer.writeBoolean(data.targetType().isPresent());
                    data.targetType().ifPresent(
                            buffer::writeResourceLocation);
                    buffer.writeBoolean(data.targetUuid().isPresent());
                    data.targetUuid().ifPresent(buffer::writeUUID);
                    buffer.writeUtf(data.playerName(), MAX_PLAYER_NAME_LENGTH);
                    buffer.writeBoolean(data.targetDisplayName().isPresent());
                    data.targetDisplayName().ifPresent(name -> data.writeDisplayName(buffer, name));
                    buffer.writeBoolean(data.hostile());
                    buffer.writeBoolean(data.capturedProfile().isPresent());
                    data.capturedProfile().ifPresent(
                            profile -> ResolvableProfile.STREAM_CODEC.encode(buffer, profile));
                }
            };

    public DisguiseData {
        if (ownerUuid == null) {
            throw new IllegalArgumentException(
                    "Disguise owner must not be null");
        }
        targetType = targetType != null
                ? targetType
                : Optional.empty();
        targetUuid = targetUuid != null
                ? targetUuid
                : Optional.empty();
        playerName = playerName != null ? playerName : "";
        targetDisplayName = targetDisplayName != null ? targetDisplayName : Optional.empty();
        capturedProfile = capturedProfile != null
                ? capturedProfile
                : Optional.empty();
    }

    private static DisguiseData fromSaved(
            UUID ownerUuid,
            Optional<ResourceLocation> targetType,
            Optional<UUID> targetUuid,
            String legacyName,
            String playerName,
            Optional<Component> displayName,
            boolean hostile,
            Optional<ResolvableProfile> capturedProfile) {
        if (playerName.isEmpty() && targetUuid.isPresent()) {
            playerName = capturedProfile.flatMap(ResolvableProfile::name).orElse(legacyName);
        }
        if (displayName.isEmpty() && !legacyName.isBlank()) {
            displayName = Optional.of(Component.literal(legacyName));
        }
        return new DisguiseData(ownerUuid, targetType, targetUuid, playerName,
                displayName, hostile, capturedProfile);
    }

    static Component snapshotDisplayName(
            Component name, Component fallback, RegistryAccess registries) {
        var ops = registries.createSerializationContext(JsonOps.INSTANCE);
        return encodeBoundedDisplayName(ops, name)
                .flatMap(encoded -> ComponentSerialization.CODEC.parse(ops, encoded).result())
                .orElse(fallback);
    }

    private static Optional<JsonElement> encodeBoundedDisplayName(
            DynamicOps<JsonElement> ops, Component name) {
        return ComponentSerialization.CODEC.encodeStart(ops, name).result()
                .filter(encoded -> encoded.toString().length() <= MAX_DISPLAY_NAME_JSON_LENGTH);
    }

    private static Component readDisplayName(RegistryFriendlyByteBuf buffer) {
        var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        String encoded = buffer.readUtf(MAX_DISPLAY_NAME_JSON_LENGTH);
        return ComponentSerialization.CODEC.parse(ops, JsonParser.parseString(encoded))
                .getOrThrow(DecoderException::new);
    }

    private void writeDisplayName(RegistryFriendlyByteBuf buffer, Component name) {
        var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        String encoded = encodeBoundedDisplayName(ops, name)
                .or(() -> encodeBoundedDisplayName(ops, fallbackDisplayName()))
                .map(JsonElement::toString)
                .orElseThrow(() -> new EncoderException("Invalid disguise display name"));
        buffer.writeUtf(encoded, MAX_DISPLAY_NAME_JSON_LENGTH);
    }

    private Component fallbackDisplayName() {
        return targetType.flatMap(BuiltInRegistries.ENTITY_TYPE::getOptional)
                .map(EntityType::getDescription)
                .orElseGet(() -> Component.literal(playerName));
    }

    public static DisguiseData blank(UUID ownerUuid) {
        return new DisguiseData(
                ownerUuid,
                Optional.empty(),
                Optional.empty(),
                "",
                Optional.empty(),
                false,
                Optional.empty());
    }

    public boolean isCaptured() {
        return targetType.isPresent() || targetUuid.isPresent();
    }
}
