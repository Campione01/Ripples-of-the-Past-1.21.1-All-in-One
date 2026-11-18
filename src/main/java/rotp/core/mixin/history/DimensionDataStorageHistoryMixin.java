package rotp.core.mixin.history;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;

import rotp.core.subsystems.history.journal.SavedDataJournal;

import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

/**
 * While a whole-world session is open: remembers how each world saved data is fetched and how often, so that a rewind
 * can read the mark's copy the way its mod reads it, and only for a mod that fetches it again. With no such session
 * open each hook reads one flag.
 */
@Mixin(DimensionDataStorage.class)
public abstract class DimensionDataStorageHistoryMixin implements SavedDataJournal.Storage {
	@Shadow @Final private Map<String, SavedData> cache;

	// a storage is read by worker threads too, as its own map is; this one must not break under that
	@Unique private final Map<String, SavedDataJournal.Entry> jojo_ripples$historyEntries = new ConcurrentHashMap<>();

	@Inject(method = "get", at = @At("HEAD"))
	private void jojo_ripples$beforeFetch(SavedData.Factory<?> factory, String name,
			CallbackInfoReturnable<SavedData> cir, @Share("jojo_ripples$cached") LocalBooleanRef cached) {
		cached.set(!SavedDataJournal.active || cache.containsKey(name));
	}

	@Inject(method = "get", at = @At("RETURN"))
	private void jojo_ripples$afterFetch(SavedData.Factory<?> factory, String name,
			CallbackInfoReturnable<SavedData> cir, @Share("jojo_ripples$cached") LocalBooleanRef cached) {
		if (!SavedDataJournal.active) {
			return;
		}
		SavedDataJournal.Entry entry = jojo_ripples$historyEntries.get(name);
		if (entry == null) {
			entry = jojo_ripples$historyEntries.computeIfAbsent(name, key -> new SavedDataJournal.Entry());
		}
		if (entry.factory != factory) {
			entry.factory = factory;
		}
		entry.fetches++;
		if (!cached.get()) {
			SavedDataJournal.firstFetch((DimensionDataStorage) (Object) this, name, cir.getReturnValue());
		}
	}

	@Inject(method = "set", at = @At("HEAD"))
	private void jojo_ripples$beforeSet(String name, SavedData data, CallbackInfo ci) {
		if (SavedDataJournal.active && cache.get(name) == null) {
			SavedDataJournal.created((DimensionDataStorage) (Object) this, name);
		}
	}

	@Override
	public Map<String, SavedDataJournal.Entry> jojo_ripples$historyEntries() {
		return jojo_ripples$historyEntries;
	}

	@Override
	public Map<String, SavedData> jojo_ripples$historyCache() {
		return cache;
	}
}
