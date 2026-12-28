package rotp.addons.twoh.overwrite.past;

import com.mojang.serialization.Codec;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;

/**
 * The saved form of a body that is no more. It is taken as the game writes it, since beings die by the dozen and hardly
 * ever come back, and becomes one that can return, with its past and without its things, when somebody asks for it. The
 * log that it lies in asks when it is saved.
 */
final class PastImage {
    static final Codec<PastImage> CODEC = CompoundTag.CODEC.xmap(PastImage::new, PastImage::tag);
    /** About what a line of its past takes. */
    private static final int LINE_BYTES = 256;

    private final CompoundTag tag;
    private int bytes;
    @Nullable private Rest rest;

    /** What it still has to become. */
    private record Rest(@Nullable PastLog past, HolderLookup.Provider registries) {}

    private PastImage(CompoundTag tag) {
        this.tag = tag;
        bytes = tag.sizeInBytes();
    }

    static PastImage of(LivingEntity being) {
        CompoundTag tag = PastLogs.saveWithout(being);
        ReviveSnapshot.putLastingEffects(being, tag);
        var image = new PastImage(tag);
        PastLog past = PastLogs.of(being);
        image.rest = new Rest(past == null ? null : past.forBody(), being.registryAccess());
        if (past != null) image.bytes += past.entries().size() * LINE_BYTES;
        return image;
    }

    /** How much it takes in memory, as the game counts it; a little more before somebody has asked for it. */
    int bytes() {
        return bytes;
    }

    /** Nobody changes it. */
    CompoundTag tag() {
        if (rest == null) return tag;
        ReviveSnapshot.makeReturnable(tag, ReviveService.rules());
        // A creeper that somebody lit would burst again as soon as it is back.
        tag.remove("ignited");
        if (rest.past() != null && !rest.past().isEmpty()) {
            CompoundTag attachments = tag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            attachments.put(PastLogs.ID.toString(), rest.past().save(rest.registries()));
            tag.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
        }
        rest = null;
        bytes = tag.sizeInBytes();
        return tag;
    }
}
