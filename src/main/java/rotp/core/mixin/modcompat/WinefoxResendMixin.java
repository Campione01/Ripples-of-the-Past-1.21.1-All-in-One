package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;

/**
 * The Winefox refuses to be removed and shows herself anew to everybody near. For a trial body that never stood in the
 * level, that leaves a copy on the clients which nothing takes away again.
 */
@Pseudo
@Mixin(targets = "com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity", remap = false)
abstract class WinefoxResendMixin {
	// Not isAddedToLevel(): the real one can lose that mark while her chunk is out of sight, and does not get it back with the view.
	@Inject(method = "maidspell$onBlockedRemoval(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", require = 0, at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$onlyInTheLevel(Entity.RemovalReason reason, CallbackInfo ci) {
		var self = (Entity) (Object) this;
		if (self.level().getEntity(self.getId()) != self) ci.cancel();
	}
}
