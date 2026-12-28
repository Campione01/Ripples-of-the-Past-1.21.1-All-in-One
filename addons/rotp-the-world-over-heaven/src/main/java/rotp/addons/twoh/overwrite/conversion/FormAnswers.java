package rotp.addons.twoh.overwrite.conversion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;

/**
 * What he asks of a change of form beside what comes out of it. The order, its price and its overwrite in the ledger carry the
 * same answers. {@link FormTable} says which of them a change takes, and what it is without any. Both sides.
 *
 * @param seconds   how long it lasts; 0 = until it is undone
 * @param walks     whether a being walks about as the block it becomes instead of standing there as one. Asked of blocks alone,
 *                  fire, fluids and portals among them; false for everything else
 * @param looksOnly whether only the picture changes and everything else stays as it was
 * @param patch     a small portal instead of one block of it
 */
public record FormAnswers(int seconds, boolean walks, boolean looksOnly, boolean patch) {
    /** Until it is undone, a block that stands, the thing itself and not its picture, one block. */
    public static final FormAnswers NONE = new FormAnswers(0, false, false, false);

    public static final Codec<FormAnswers> CODEC = RecordCodecBuilder.create(answers -> answers.group(
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("seconds", 0).forGetter(FormAnswers::seconds),
            Codec.BOOL.optionalFieldOf("walks", false).forGetter(FormAnswers::walks),
            Codec.BOOL.optionalFieldOf("looks_only", false).forGetter(FormAnswers::looksOnly),
            Codec.BOOL.optionalFieldOf("patch", false).forGetter(FormAnswers::patch)).apply(answers, FormAnswers::new));
    public static final StreamCodec<ByteBuf, FormAnswers> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FormAnswers::seconds,
            ByteBufCodecs.BOOL, FormAnswers::walks,
            ByteBufCodecs.BOOL, FormAnswers::looksOnly,
            ByteBufCodecs.BOOL, FormAnswers::patch, FormAnswers::new);

    public FormAnswers {
        if (seconds < 0) throw new IllegalArgumentException("A form cannot last for " + seconds + " seconds");
    }

    /** @param time how long it lasts, 0 = until it is undone */
    public FormAnswers withSeconds(int time) {
        return time == seconds ? this : new FormAnswers(time, walks, looksOnly, patch);
    }

    public FormAnswers withPatch(boolean small) {
        return small == patch ? this : new FormAnswers(seconds, walks, looksOnly, small);
    }

    /** Whether he has switched this on. */
    public boolean has(FormSwitch choice) {
        return switch (choice) {
            case LOOKS_ONLY -> looksOnly;
            case WALKS -> walks;
            case STILL -> !walks;
        };
    }
}
