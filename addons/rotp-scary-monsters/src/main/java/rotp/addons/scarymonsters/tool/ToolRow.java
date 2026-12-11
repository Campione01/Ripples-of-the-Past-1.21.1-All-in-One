package rotp.addons.scarymonsters.tool;

import java.util.Optional;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

public record ToolRow(UUID id, ItemStack icon, int damage, int maxDamage, int kills, ToolPlace place,
        Component who, Optional<BlockPos> pos, ToolPlace lastPlace, long lastSeenTicksAgo, boolean removable) {
    private static final int MAX_HOLDER_NAME_LENGTH = 128;
    private static final Codec<Component> HOLDER_NAME_CODEC = ComponentSerialization.flatCodec(MAX_HOLDER_NAME_LENGTH);
    public static final StreamCodec<RegistryFriendlyByteBuf, ToolRow> STREAM_CODEC =
            StreamCodec.of(ToolRow::encode, ToolRow::decode);

    private static void encode(RegistryFriendlyByteBuf buffer, ToolRow row) {
        UUIDUtil.STREAM_CODEC.encode(buffer, row.id);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, row.icon);
        buffer.writeVarInt(row.damage);
        buffer.writeVarInt(row.maxDamage);
        buffer.writeVarInt(row.kills);
        buffer.writeEnum(row.place);
        writeHolderName(buffer, row.who);
        buffer.writeOptional(row.pos, (out, pos) -> out.writeBlockPos(pos));
        buffer.writeEnum(row.lastPlace);
        buffer.writeVarLong(row.lastSeenTicksAgo);
        buffer.writeBoolean(row.removable);
    }

    private static ToolRow decode(RegistryFriendlyByteBuf buffer) {
        return new ToolRow(UUIDUtil.STREAM_CODEC.decode(buffer), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readEnum(ToolPlace.class),
                readHolderName(buffer), buffer.readOptional(in -> in.readBlockPos()), buffer.readEnum(ToolPlace.class),
                buffer.readVarLong(), buffer.readBoolean());
    }

    private static void writeHolderName(RegistryFriendlyByteBuf buffer, Component name) {
        String json = name.tryCollapseToString() == null ? holderNameJson(buffer, name) : null;
        buffer.writeBoolean(json != null);
        buffer.writeUtf(json != null ? json : name.getString(MAX_HOLDER_NAME_LENGTH), MAX_HOLDER_NAME_LENGTH);
    }

    private static String holderNameJson(RegistryFriendlyByteBuf buffer, Component name) {
        var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var encoded = HOLDER_NAME_CODEC.encodeStart(ops, name).result();
        if (encoded.isEmpty() && name.getContents() instanceof TranslatableContents translation) {
            encoded = HOLDER_NAME_CODEC.encodeStart(ops, name.plainCopy()).result()
                    .or(() -> HOLDER_NAME_CODEC.encodeStart(ops, Component.translatable(translation.getKey())).result());
        }
        return encoded.map(JsonElement::getAsString).orElse(null);
    }

    private static Component readHolderName(RegistryFriendlyByteBuf buffer) {
        boolean structured = buffer.readBoolean();
        String encoded = buffer.readUtf(MAX_HOLDER_NAME_LENGTH);
        if (!structured) return Component.literal(encoded);
        var ops = buffer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        return HOLDER_NAME_CODEC.parse(ops, new JsonPrimitive(encoded)).getOrThrow(DecoderException::new);
    }
}
