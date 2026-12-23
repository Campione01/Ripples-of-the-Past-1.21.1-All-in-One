package rotp.core.subsystems.history.journal;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.SilentBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** The listeners of {@link SilentBlocks#listen}, asked by each of the service's own block writers. */
public final class SilentWriteListeners {
	private static final Logger LOGGER = LogUtils.getLogger();

	private record Entry(ResourceLocation owner, SilentBlocks.WriteListener listener) {}

	private static volatile Entry[] entries = {};
	private static final Set<ResourceLocation> FAILED = ConcurrentHashMap.newKeySet();

	private SilentWriteListeners() {}

	public static synchronized void add(ResourceLocation owner, SilentBlocks.WriteListener listener) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(listener, "listener");
		if (Arrays.stream(entries).anyMatch(entry -> entry.owner().equals(owner))) {
			throw new IllegalStateException("Duplicate listener for silent block writes: " + owner);
		}
		Entry[] more = Arrays.copyOf(entries, entries.length + 1);
		more[entries.length] = new Entry(owner, listener);
		entries = more;
	}

	/** Right before a loaded chunk's block is written. A failing listener is logged once; the write goes on. */
	public static void beforeWrite(ServerLevel level, BlockPos pos) {
		for (Entry entry : entries) {
			try {
				entry.listener().beforeWrite(level, pos);
			}
			catch (RuntimeException exception) {
				if (FAILED.add(entry.owner())) {
					LOGGER.error("The listener of {} for silent block writes failed; further failures are not logged",
							entry.owner(), exception);
				}
			}
		}
	}
}
