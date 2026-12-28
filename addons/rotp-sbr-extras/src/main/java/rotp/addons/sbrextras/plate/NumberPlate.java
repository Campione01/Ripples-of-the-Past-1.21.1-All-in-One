package rotp.addons.sbrextras.plate;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

/** The number is a printed string. Only race entry issues a registration ID. */
public record NumberPlate(String number, int cloth, int base, int text, Optional<UUID> registration) {
    public static final NumberPlate DEFAULT = new NumberPlate("1", color(DyeColor.LIGHT_BLUE),
            color(DyeColor.WHITE), color(DyeColor.BLACK), Optional.empty());
    public static final Codec<NumberPlate> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("number").forGetter(NumberPlate::number),
            Codec.INT.fieldOf("cloth").forGetter(NumberPlate::cloth),
            Codec.INT.fieldOf("plate").forGetter(NumberPlate::base),
            Codec.INT.fieldOf("text").forGetter(NumberPlate::text),
            UUIDUtil.CODEC.optionalFieldOf("registration").forGetter(NumberPlate::registration)
    ).apply(instance, NumberPlate::new));
    public static final StreamCodec<ByteBuf, NumberPlate> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(3), NumberPlate::number,
            ByteBufCodecs.INT, NumberPlate::cloth,
            ByteBufCodecs.INT, NumberPlate::base,
            ByteBufCodecs.INT, NumberPlate::text,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), NumberPlate::registration, NumberPlate::new);

    public NumberPlate {
        if (!valid(number)) {
            throw new IllegalArgumentException("A plate needs one to three digits");
        }
    }

    public static boolean valid(String number) {
        return number.matches("[0-9]{1,3}");
    }

    public static int color(DyeColor dye) {
        return dye.getTextureDiffuseColor() & 0xFFFFFF;
    }

    public static NumberPlate get(ItemStack stack) {
        return stack.getOrDefault(PlateFeature.DATA.get(), DEFAULT);
    }

    public static void set(ItemStack stack, NumberPlate plate) {
        PlateField.clearChanged(stack, get(stack), plate);
        stack.set(PlateFeature.DATA.get(), plate);
    }

    public static ItemStack stack(String number, int cloth, int base, int text) {
        var stack = new ItemStack(PlateFeature.ITEM.get());
        set(stack, new NumberPlate(number, cloth, base, text, Optional.empty()));
        return stack;
    }

    public NumberPlate colors(int cloth, int base, int text) {
        return new NumberPlate(number, cloth, base, text, registration);
    }

    public NumberPlate renumber(String next) {
        return new NumberPlate(next, cloth, base, text, registration);
    }

    NumberPlate register(UUID id) {
        return new NumberPlate(number, cloth, base, text, Optional.of(id));
    }

    public enum Preset {
        VALKYRIE("valkyrie", "636", color(DyeColor.CYAN), color(DyeColor.WHITE), color(DyeColor.BLUE)),
        SLOW_DANCER("slow_dancer", "939"),
        SILVER_BULLET("silver_bullet", "001"),
        ABDUL_CAMEL("abdul_camel", "017");

        public final String key;
        private final NumberPlate plate;

        Preset(String name, String number) {
            this(name, number, DEFAULT.cloth(), DEFAULT.base(), DEFAULT.text());
        }

        Preset(String name, String number, int cloth, int base, int text) {
            key = "item.rotp_sbr_extras.number_plate." + name;
            plate = new NumberPlate(number, cloth, base, text, Optional.empty());
        }

        public ItemStack create() {
            var stack = new ItemStack(PlateFeature.ITEM.get());
            set(stack, plate);
            stack.set(DataComponents.ITEM_NAME, Component.translatable(key));
            return stack;
        }
    }
}
