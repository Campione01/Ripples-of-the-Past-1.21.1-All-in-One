package rotp.core.mixin.history;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.history.area.AreaRuntime;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Tells the world-history service which block entities have changed what they hold; every one that wants to be saved
 * reports here. While no place is remembered it reads one flag.
 */
@Mixin(Level.class)
public abstract class LevelHistoryMixin {
	@Inject(method = "blockEntityChanged", at = @At("HEAD"))
	private void jojo_ripples$blockEntityChanged(BlockPos pos, CallbackInfo ci) {
		AreaRuntime.contentsChanged((Level) (Object) this, pos);
	}
}
