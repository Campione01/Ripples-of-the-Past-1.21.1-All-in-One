package rotp.core.api.hamon;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * Owner-keyed providers of a {@link HamonForm}, asked every tick on both sides for whoever has Hamon. With several
 * forms for one user the strongest counts alone.
 */
public final class HamonForms {
	@FunctionalInterface
	public interface Provider {
		/** The form this user's body gives its Hamon now, null for none. */
		@Nullable
		HamonForm form(LivingEntity user);
	}

	private record Entry(ResourceLocation owner, Provider provider) {}

	private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
	private static volatile Entry[] entries = new Entry[0];

	private HamonForms() {}

	public static synchronized void register(ResourceLocation owner, Provider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, provider) != null) {
			throw new IllegalStateException("Duplicate Hamon form: " + owner);
		}
		entries = PROVIDERS.entrySet().stream()
				.map(entry -> new Entry(entry.getKey(), entry.getValue()))
				.toArray(Entry[]::new);
	}

	/** HamonData asks this once a tick and keeps the answer; everybody else asks HamonData. */
	@ApiStatus.Internal
	public static HamonForm resolve(LivingEntity user) {
		HamonForm strongest = HamonForm.ORDINARY;
		for (Entry entry : entries) {
			try {
				HamonForm form = entry.provider.form(user);
				if (form != null && (strongest == HamonForm.ORDINARY
						|| form.strengthFactor(1.0F) > strongest.strengthFactor(1.0F))) {
					strongest = form;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("Hamon form {} failed.", entry.owner, error);
			}
		}
		return strongest;
	}
}
