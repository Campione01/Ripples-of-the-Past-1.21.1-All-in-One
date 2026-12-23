package rotp.core.mixin.history;

import java.util.Map;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;

@Mixin(value = AttachmentHolder.class, remap = false)
public interface AttachmentHolderHistoryAccessor {
	@Accessor("attachments")
	@Nullable Map<AttachmentType<?>, Object> jojo_ripples$historyAttachments();

	/** Adds and replaces; a type the data does not name stays. */
	@Invoker("deserializeAttachments")
	void jojo_ripples$historyReadAttachments(HolderLookup.Provider registries, CompoundTag data);
}
