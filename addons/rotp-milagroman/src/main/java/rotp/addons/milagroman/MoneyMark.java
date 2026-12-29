package rotp.addons.milagroman;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What makes an emerald, an ingot or a nugget cursed money.
 *
 * @param serial which hosting of the curse it belongs to; {@link #NOBODYS} until somebody takes it from the cursed villager
 * @param note   where it belongs: the number of the host's bag, or of the {@link Ledger.Out} it is. {@link Ledger} decides
 *               whether both still hold; money that they do not hold for is worth nothing and goes wherever it is touched.
 */
public record MoneyMark(long serial, int note) {
    static final long NOBODYS = 0;
    static final MoneyMark OWNERLESS = new MoneyMark(NOBODYS, 0);

    static final Codec<MoneyMark> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("serial").forGetter(MoneyMark::serial),
            Codec.INT.fieldOf("note").forGetter(MoneyMark::note)).apply(instance, MoneyMark::new));
    static final StreamCodec<ByteBuf, MoneyMark> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, MoneyMark::serial, ByteBufCodecs.VAR_INT, MoneyMark::note, MoneyMark::new);

    boolean isOwnerless() {
        return serial == NOBODYS;
    }

    /** The number printed on the money: two letters, four digits and the 13R of the yen notes. The same for all money of one host. */
    public String printed() {
        // An odd number to add, so that the money that is nobody's has a number as well.
        long mixed = (serial + 0x5DEECE66DL) * 0x9E3779B97F4A7C15L;
        char first = (char) ('A' + (mixed >>> 56) % 26);
        char second = (char) ('A' + (mixed >>> 48 & 0xFF) % 26);
        return String.format(java.util.Locale.ROOT, "%c%c %04d13R", first, second, (mixed >>> 16 & 0xFFFFFFFFL) % 10_000);
    }
}
