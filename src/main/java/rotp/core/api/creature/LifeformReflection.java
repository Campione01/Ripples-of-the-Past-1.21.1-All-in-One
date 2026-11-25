package rotp.core.api.creature;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.resources.ResourceLocation;

/**
 * Whom a counting Gold Experience lifeform turns hits back on. As in 1.16 it turns back everyone's, its creator's and
 * his friends' too; a Stand registered here spares them instead, and their hits on its user's counting lifeforms are
 * cancelled (the owner: 「也會反彈，黃鎮除外」 — Requiem). Decided by the creator's Stand at the moment of the hit. A hit of
 * the creator or a friend that is turned back earns the creator no Resolve. A lifeform past its counting time turns
 * nothing back.
 */
public final class LifeformReflection {
	private static final Set<ResourceLocation> SPARING = ConcurrentHashMap.newKeySet();

	private LifeformReflection() {}

	/** Both sides, in the mod constructor: this Stand's users' lifeforms spare them and their friends. */
	public static void spareCreatorAndFriends(ResourceLocation standId) {
		SPARING.add(Objects.requireNonNull(standId, "standId"));
	}

	/** Whether the creator's Stand now spares him and his friends. */
	public static boolean sparesCreatorAndFriends(@Nullable StandPower creator) {
		return creator != null && creator.getPowerType() != null && SPARING.contains(creator.getPowerType().getId());
	}

	@ApiStatus.Internal
	public static void forget(ResourceLocation standId) {
		SPARING.remove(standId);
	}
}
