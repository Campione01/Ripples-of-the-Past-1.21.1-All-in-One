package rotp.addons.anubis.api;

import java.util.Optional;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * The spirit of Anubis living in a sword. It lies on the stack, and any sword can carry it, whatever mod it comes from:
 * everything of Anubis asks {@link #of} and never which item it is. A sword without it is only steel.
 * <p>
 * Only what hardly ever changes stands here. Every change of a held stack makes the hand rise anew and breaks the combos of
 * other mods, so whatever moves in a fight belongs into the hold ({@code Grip}) or the world's ledger.
 *
 * @param spirit whether this stack is the spirit's newest home; empty as it comes out of a command or the creative tab, until
 * somebody has it
 * @param lent the holder's Stand has the blade, and this stack is what is left with the holder
 */
public record Dwelling(Optional<SwordIdentity> spirit, boolean lent) {
    /** The world has not seen it yet. */
    public static final Dwelling UNSEEN = new Dwelling(Optional.empty(), false);

    // Lenient: a stack with an unreadable component is lost with everything on it, and here it is somebody's own sword.
    public static final Codec<Dwelling> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            SwordIdentity.CODEC.lenientOptionalFieldOf("spirit").forGetter(Dwelling::spirit),
            Codec.BOOL.lenientOptionalFieldOf("lent", false).forGetter(Dwelling::lent)
    ).apply(instance, Dwelling::new));
    public static final StreamCodec<ByteBuf, Dwelling> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(SwordIdentity.STREAM_CODEC), Dwelling::spirit,
            ByteBufCodecs.BOOL, Dwelling::lent,
            Dwelling::new);

    /** The spirit that lives in this stack, or null when it is only steel. Both sides. */
    @Nullable
    public static Dwelling of(ItemStack stack) {
        return stack.get(SwordStacks.DWELLING);
    }
}
