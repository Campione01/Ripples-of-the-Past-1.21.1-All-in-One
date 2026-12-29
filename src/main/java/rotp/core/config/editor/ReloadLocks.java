package rotp.core.config.editor;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.concurrent.locks.Lock;
import java.util.function.Supplier;
import javax.annotation.Nullable;

import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.core.JojoMod;

/**
 * FML's file watcher reads a changed config file and puts its values in place on a thread of its own, and holds that
 * config's lock from the first to the last. An edit made meanwhile would be written over by the older file.
 */
final class ReloadLocks {
	private ReloadLocks() {}

	/** The lock of the config this spec belongs to; null if no file is watched for it, or the lock is out of reach. */
	static @Nullable Lock of(ModConfigSpec spec) {
		ModConfig config = ModConfigs.getFileMap().values().stream()
				.filter(candidate -> candidate.getSpec() == spec).findFirst().orElse(null);
		if (config == null) return null;
		try {
			// FML's own save takes it only for the event it posts afterwards.
			var field = ModConfig.class.getDeclaredField("lock");
			if (field.trySetAccessible() && field.get(config) instanceof Lock lock) return lock;
			JojoMod.getLogger().error("Could not access the reload lock of {}", config.getFileName());
		}
		catch (ReflectiveOperationException | SecurityException error) {
			JojoMod.getLogger().error("Could not access the reload lock of {}", config.getFileName(), error);
		}
		return null;
	}

	/** Runs the edit while none of these specs' files can be read again. */
	static <T> T holding(Collection<ModConfigSpec> specs, Supplier<T> edit) {
		Deque<Lock> held = new ArrayDeque<>();
		try {
			for (ModConfigSpec spec : specs) {
				Lock lock = of(spec);
				if (lock != null) {
					lock.lock();
					held.push(lock);
				}
			}
			return edit.get();
		}
		finally {
			held.forEach(Lock::unlock);
		}
	}
}
