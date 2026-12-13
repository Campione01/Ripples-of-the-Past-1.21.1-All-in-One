package rotp.core.api.entity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.core.JojoMod;

/** Ask on the server before spending a rescue or changing the victim. Any owner can veto. */
public final class LivingRevivalBlockers {
	private static final Map<ResourceLocation, LivingRevivalBlocker> BLOCKERS = new LinkedHashMap<>();
	private static volatile List<Map.Entry<ResourceLocation, LivingRevivalBlocker>> snapshot = List.of();

	private LivingRevivalBlockers() {}

	public static synchronized void register(ResourceLocation owner, LivingRevivalBlocker blocker) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(blocker, "blocker");
		if (BLOCKERS.putIfAbsent(owner, blocker) != null) {
			throw new IllegalStateException("Duplicate living revival blocker: " + owner);
		}
		snapshot = List.copyOf(BLOCKERS.entrySet());
	}

	public static boolean isBlocked(LivingEntity entity, LivingRevivalKind kind) {
		return anyBlocks(blocker -> blocker.isBlocked(entity, kind));
	}

	public static boolean isBlocked(MinecraftServer server, UUID identity, EntityType<?> type, LivingRevivalKind kind) {
		return anyBlocks(blocker -> blocker.isBlocked(server, identity, type, kind));
	}

	private static boolean anyBlocks(Predicate<LivingRevivalBlocker> query) {
		for (var entry : snapshot) {
			try {
				if (query.test(entry.getValue())) {
					return true;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("Living revival blocker {} failed.", entry.getKey(), error);
			}
		}
		return false;
	}
}
