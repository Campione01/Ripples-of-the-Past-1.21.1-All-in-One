package rotp.addons.anubis.sword;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * What everybody can see of our own steel, with the spirit in it or without: the antique sword has a scabbard, it can break and it can
 * rust. Lies on its stack and on that of its broken-off point, which only ever says how rusty it is; no other sword has it.
 *
 * @param bare out of its scabbard
 * @param broken only half of the blade is left on the hilt
 * @param rustStage 0 bright, {@link #MAX_RUST_STAGE} eaten through
 */
public record AntiqueSwordState(boolean bare, boolean broken, int rustStage) {
    public static final int MAX_RUST_STAGE = 3;
    public static final AntiqueSwordState NEW = new AntiqueSwordState(false, false, 0);

    // Lenient: a stack with an unreadable component is lost with everything on it.
    private static final Codec<AntiqueSwordState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.lenientOptionalFieldOf("bare", false).forGetter(AntiqueSwordState::bare),
            Codec.BOOL.lenientOptionalFieldOf("broken", false).forGetter(AntiqueSwordState::broken),
            Codec.INT.lenientOptionalFieldOf("rust", 0).forGetter(AntiqueSwordState::rustStage)
    ).apply(instance, AntiqueSwordState::new));
    private static final StreamCodec<ByteBuf, AntiqueSwordState> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, AntiqueSwordState::bare,
            ByteBufCodecs.BOOL, AntiqueSwordState::broken,
            ByteBufCodecs.VAR_INT, AntiqueSwordState::rustStage,
            AntiqueSwordState::new);
    static final DataComponentType<AntiqueSwordState> TYPE =
            DataComponentType.<AntiqueSwordState>builder().persistent(CODEC).networkSynchronized(STREAM_CODEC).build();

    public AntiqueSwordState {
        rustStage = Mth.clamp(rustStage, 0, MAX_RUST_STAGE);
    }

    /** Both sides; {@link #NEW} for every other sword. */
    public static AntiqueSwordState of(ItemStack stack) {
        return stack.getOrDefault(TYPE, NEW);
    }

    /** Server: nothing when the stack says so already. */
    public void writeTo(ItemStack stack) {
        if (!of(stack).equals(this)) {
            stack.set(TYPE, this);
        }
    }

    public AntiqueSwordState withBare(boolean now) {
        return new AntiqueSwordState(now, broken, rustStage);
    }

    public AntiqueSwordState withBroken(boolean now) {
        return new AntiqueSwordState(bare, now, rustStage);
    }

    public AntiqueSwordState withRust(int stage) {
        return new AntiqueSwordState(bare, broken, stage);
    }

    /** Server, for our own kinds: one stage further. False when it is eaten through already. */
    static boolean rustFurther(ItemStack stack) {
        AntiqueSwordState now = of(stack);
        AntiqueSwordState next = now.withRust(now.rustStage + 1);
        next.writeTo(stack);
        return !next.equals(now);
    }
}
