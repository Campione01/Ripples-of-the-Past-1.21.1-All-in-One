package rotp.core.mixin.entity_like_player.npc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;

import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.attachment.AttachmentSync;
import net.neoforged.neoforge.attachment.AttachmentType;

@Mixin(value = AttachmentSync.class, remap = false)
public abstract class AttachmentSyncMixin {
	// The wrapper shares its body's network id. Its player attachments belong only to the wrapper.
	@Inject(method = "syncEntityUpdate", at = @At("HEAD"), cancellable = true, remap = false)
	private static void jojo_ripples$keepWrapperAttachmentsLocal(Entity entity, AttachmentType<?> type, CallbackInfo ci) {
		if (entity instanceof ServerPlayerLivingWrapper) {
			ci.cancel();
		}
	}
}
