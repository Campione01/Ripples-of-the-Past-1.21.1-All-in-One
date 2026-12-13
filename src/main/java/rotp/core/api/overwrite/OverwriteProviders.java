package rotp.core.api.overwrite;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import rotp.core.core.JojoMod;

/**
 * Register stateless providers in common setup's enqueued work. Registration never needs a
 * running world or a host. A data loader should take one snapshot for the entire reload.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class OverwriteProviders {
	private static final Map<ResourceLocation, Registration> REGISTRATIONS = new LinkedHashMap<>();
	private static boolean frozen;

	private OverwriteProviders() {}

	/** Schemas are captured once at registration, never queried from a live world during reload. */
	public record Registration(String owner, ResourceLocation handlerId, OverwriteProvider provider,
			Map<ResourceLocation, OperationSchema> schemas) {
		public Registration {
			Objects.requireNonNull(owner);
			Objects.requireNonNull(handlerId);
			Objects.requireNonNull(provider);
			schemas = Map.copyOf(schemas);
		}
	}

	public record Snapshot(Map<ResourceLocation, Registration> registrations) {
		public Snapshot {
			registrations = Map.copyOf(registrations);
		}

		public Optional<Registration> find(ResourceLocation handlerId) {
			return Optional.ofNullable(registrations.get(handlerId));
		}
	}

	public static synchronized void register(String owner, ResourceLocation handlerId, OverwriteProvider provider) {
		if (frozen) throw new IllegalStateException("Overwrite registration is frozen: " + handlerId);
		Registration existing = REGISTRATIONS.get(handlerId);
		if (existing != null) {
			throw new IllegalStateException("Duplicate overwrite handler " + handlerId
					+ " registered by " + existing.owner() + " and " + owner);
		}
		if (!handlerId.getNamespace().equals(owner)) {
			throw new IllegalArgumentException("Overwrite handler " + handlerId + " must belong to " + owner);
		}
		var schemas = new LinkedHashMap<ResourceLocation, OperationSchema>();
		for (var schema : provider.schema()) {
			if (schemas.putIfAbsent(schema.operationId(), schema) != null) {
				throw new IllegalArgumentException("Duplicate operation " + schema.operationId() + " for " + handlerId);
			}
		}
		if (schemas.isEmpty()) throw new IllegalArgumentException("No operations for " + handlerId);
		REGISTRATIONS.put(handlerId, new Registration(owner, handlerId, provider, schemas));
	}

	public static synchronized Optional<Registration> find(ResourceLocation handlerId) {
		return Optional.ofNullable(REGISTRATIONS.get(handlerId));
	}

	public static synchronized Snapshot snapshot() {
		return new Snapshot(REGISTRATIONS);
	}

	@SubscribeEvent
	static void afterSetup(FMLLoadCompleteEvent event) {
		event.enqueueWork(OverwriteProviders::freeze);
	}

	static synchronized void freeze() {
		frozen = true;
	}
}
