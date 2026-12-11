package rotp.addons.whitesnake.disc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

final class DiscDisplayName {
    private static final int MAX_LITERAL_LENGTH = 64;
    private static final int MAX_NAME_SIZE = 4096;

    // The vanilla codec reads the old bare strings as literal components.
    static final Codec<Component> CODEC = ComponentSerialization.CODEC.validate(DiscDisplayName::validateSize);
    static final StreamCodec<RegistryFriendlyByteBuf, Component> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC, () -> NbtAccounter.create(2L * MAX_NAME_SIZE));

    private DiscDisplayName() {}

    static Component snapshot(Component name) {
        if (name == null) {
            return Component.empty();
        }
        if (name.getContents() instanceof PlainTextContents text && name.getSiblings().isEmpty()
                && text.text().length() > MAX_LITERAL_LENGTH) {
            String literal = text.text();
            int end = MAX_LITERAL_LENGTH;
            if (Character.isSurrogatePair(literal.charAt(end - 1), literal.charAt(end))) {
                end--;
            }
            name = Component.literal(literal.substring(0, end)).withStyle(name.getStyle());
        }
        Component copy = name.copy();
        return validateSize(copy).result()
                .or(() -> validateSize(copy.plainCopy()).result())
                .orElseGet(Component::empty);
    }

    private static DataResult<Component> validateSize(Component name) {
        return ComponentSerialization.CODEC.encodeStart(NbtOps.INSTANCE, name).flatMap(encoded ->
                encoded.sizeInBytes() <= MAX_NAME_SIZE ? DataResult.success(name)
                        : DataResult.error(() -> "Disc display name exceeds " + MAX_NAME_SIZE + " bytes"));
    }
}
