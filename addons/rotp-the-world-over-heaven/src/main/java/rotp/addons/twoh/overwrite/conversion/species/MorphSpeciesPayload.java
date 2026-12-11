package rotp.addons.twoh.overwrite.conversion.species;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.handler.codec.DecoderException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public record MorphSpeciesPayload(long revision, int entityId, UUID entityUuid, @Nullable ResourceLocation species,
        Map<String, SpeciesEntry> traits) implements CustomPacketPayload {
    public static final Type<MorphSpeciesPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("rotp_twoh", "morph_species"));
    public static final StreamCodec<FriendlyByteBuf, MorphSpeciesPayload> STREAM_CODEC =
            StreamCodec.of(MorphSpeciesPayload::encode, MorphSpeciesPayload::decode);

    public MorphSpeciesPayload {
        traits = Map.copyOf(traits);
        if (revision < 0 || traits.size() > 28 || species == null && !traits.isEmpty()) {
            throw new IllegalArgumentException("Invalid morph species snapshot");
        }
    }

    private static void encode(FriendlyByteBuf buf, MorphSpeciesPayload payload) {
        buf.writeVarLong(payload.revision());
        buf.writeVarInt(payload.entityId());
        buf.writeUUID(payload.entityUuid());
        buf.writeBoolean(payload.species() != null);
        if (payload.species() != null) buf.writeResourceLocation(payload.species());
        buf.writeVarInt(payload.traits().size());
        payload.traits().forEach((name, entry) -> {
            buf.writeUtf(name, 40);
            buf.writeUtf(entry.parameters().toString(), 3072);
        });
    }

    private static MorphSpeciesPayload decode(FriendlyByteBuf buf) {
        long revision = buf.readVarLong();
        int id = buf.readVarInt();
        UUID uuid = buf.readUUID();
        ResourceLocation species = buf.readBoolean() ? buf.readResourceLocation() : null;
        int count = buf.readVarInt();
        if (count < 0 || count > 28) throw new DecoderException("Invalid morph trait count");
        var traits = new LinkedHashMap<String, SpeciesEntry>();
        for (int i = 0; i < count; i++) {
            String name = buf.readUtf(40);
            JsonObject parameters = JsonParser.parseString(buf.readUtf(3072)).getAsJsonObject();
            parameters.addProperty("type", name);
            var entry = SpeciesSchema.readTrait(parameters);
            if (traits.putIfAbsent(name, entry) != null) throw new DecoderException("Duplicate morph trait");
        }
        return new MorphSpeciesPayload(revision, id, uuid, species, traits);
    }

    @Override
    public Type<MorphSpeciesPayload> type() {
        return TYPE;
    }
}
