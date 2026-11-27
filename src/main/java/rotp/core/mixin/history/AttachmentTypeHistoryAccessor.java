package rotp.core.mixin.history;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

@Mixin(value = AttachmentType.class, remap = false)
public interface AttachmentTypeHistoryAccessor<T> {
	@Accessor("serializer")
	@Nullable IAttachmentSerializer<?, T> jojo_ripples$historySerializer();

}
