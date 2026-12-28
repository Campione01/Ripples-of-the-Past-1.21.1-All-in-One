package rotp.core.api.interplay;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/** A null trigger is a physical interaction. Target kinds are the names used by the caller. */
public record InterplayRule(@Nullable Element trigger, String targetKind, List<ResourceLocation> stands) {
	public InterplayRule {
		if (Objects.requireNonNull(targetKind, "targetKind").isBlank()) {
			throw new IllegalArgumentException("Missing interplay target kind");
		}
		stands = List.copyOf(stands);
	}

	public static InterplayRule of(@Nullable Element trigger, String targetKind, ResourceLocation... stands) {
		return new InterplayRule(trigger, targetKind, List.of(stands));
	}
}
