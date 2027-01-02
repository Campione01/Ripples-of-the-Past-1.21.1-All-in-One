package rotp.addons.oasis.ground;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/**
 * A domain as everybody who sees its wearer knows it, synced with his controller.
 *
 * @param middle as {@link Domain#middle()}
 * @param since the game time it was opened at
 */
public record DomainView(BlockPos middle, long since, HardLand hardLand) {
    private static final String MIDDLE = "Middle";
    private static final String SINCE = "Since";
    private static final String HARD = "Hard";

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong(MIDDLE, middle.asLong());
        tag.putLong(SINCE, since);
        tag.put(HARD, hardLand.save());
        return tag;
    }

    /** @return null for the empty tag of a controller without a domain */
    @Nullable
    public static DomainView load(CompoundTag tag) {
        return tag.contains(MIDDLE) ? new DomainView(BlockPos.of(tag.getLong(MIDDLE)), tag.getLong(SINCE),
                HardLand.load(tag.getCompound(HARD))) : null;
    }
}
