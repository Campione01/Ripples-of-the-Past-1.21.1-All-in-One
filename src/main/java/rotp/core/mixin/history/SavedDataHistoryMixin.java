package rotp.core.mixin.history;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.history.journal.SavedDataJournal;

import net.minecraft.world.level.saveddata.SavedData;

/**
 * A saved data object that a whole-world rewind replaced is no longer saved. If its mod still changes it, the mod
 * holds the object instead of fetching it, and the service must leave that name alone from then on.
 */
@Mixin(SavedData.class)
public abstract class SavedDataHistoryMixin implements SavedDataJournal.Retirable {
	@Unique @Nullable private SavedDataJournal.Retired jojo_ripples$retired;

	@Inject(method = "setDirty(Z)V", at = @At("HEAD"))
	private void jojo_ripples$retiredChanged(boolean dirty, CallbackInfo ci) {
		SavedDataJournal.Retired retired = jojo_ripples$retired;
		if (dirty && retired != null) {
			SavedDataJournal.retiredChanged((SavedData) (Object) this, retired);
		}
	}

	@Override
	@Nullable
	public SavedDataJournal.Retired jojo_ripples$retired() {
		return jojo_ripples$retired;
	}

	@Override
	public void jojo_ripples$retire(@Nullable SavedDataJournal.Retired retired) {
		jojo_ripples$retired = retired;
	}
}
