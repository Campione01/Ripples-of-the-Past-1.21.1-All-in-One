package rotp.core.subsystems.history.image;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * An entity or a player as saved at some moment: its own data without its passengers, the level it was in, and what it
 * rode. Passengers are images of their own.
 */
public record EntityImage(TagBytes data, ResourceKey<Level> dimension, @Nullable UUID vehicle) {

	public int size() {
		return data.size() + 48;
	}
}
