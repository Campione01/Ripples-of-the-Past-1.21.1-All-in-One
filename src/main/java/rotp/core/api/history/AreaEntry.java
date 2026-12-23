package rotp.core.api.history;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A noted place, or a write that can still be undone, as the core lists it.
 *
 * @param gameTime       the level's game time when it was noted or written, in ticks
 * @param realTimeMillis the same moment on the server's clock, in milliseconds since 1970
 */
public record AreaEntry(AreaLabel label, ResourceKey<Level> dimension, AreaShape shape, long gameTime,
		long realTimeMillis) {}
