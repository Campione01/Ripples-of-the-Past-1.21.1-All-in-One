package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.attachment.AttachmentHolder;

/**
 * Reads saved data attachments into a live holder, as the holder's own load does. An entity has no public way to do
 * that for one attachment; the fate ledger needs it to set the recorded keys of another mod's data on a subject.
 */
@Mixin(value = AttachmentHolder.class, remap = false)
public interface AttachmentHolderFateAccessor {

	@Invoker("deserializeAttachments")
	void jojo_ripples$deserializeAttachments(HolderLookup.Provider provider, CompoundTag tag);
}
