package rotp.core.mixin.history;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.StandProofHistory;

@Mixin(PersistentEntitySectionManager.class)
public abstract class PersistentEntitySectionManagerHistoryMixin {
	@Inject(method = "unloadEntity", at = @At("RETURN"))
	private void jojo_ripples$preserveProtectedCarrier(EntityAccess stored, CallbackInfo ci) {
		if (HistoryRuntime.anySession && stored instanceof Entity entity && entity.level() instanceof ServerLevel level
				&& StandProofHistory.hasProtectedContents(entity)) {
			HistoryRuntime runtime = HistoryRuntime.of(level.getServer());
			if (runtime != null) {
				runtime.protectedEntityStored(entity);
			}
		}
	}
}
