package rotp.core.api.healing;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The add-ons' own restorations of items, one for each owner; the first registered one that answers for a stack has it. One
 * that throws is named in the log and never asked again.
 */
public final class CrazyDiamondItemRestorations {
	// replaced whole: the client asks for every frame a warning is drawn, beside the server
	private static volatile Map<ResourceLocation, CrazyDiamondItemRestoration> restorations = Map.of();

	private CrazyDiamondItemRestorations() {}

	/** @throws IllegalStateException if this owner has one already */
	public static synchronized void register(ResourceLocation owner, CrazyDiamondItemRestoration restoration) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(restoration, "restoration");
		Map<ResourceLocation, CrazyDiamondItemRestoration> all = new LinkedHashMap<>(restorations);
		if (all.putIfAbsent(owner, restoration) != null) {
			throw new IllegalStateException("Duplicate Crazy Diamond item restoration: " + owner);
		}
		restorations = all;
	}

	@ApiStatus.Internal
	public static boolean canRestore(ItemStack stack) {
		return ownerFor(stack) != null;
	}

	@ApiStatus.Internal
	public static int restoreStep(LivingEntity user, StandEntity crazyDiamond, ItemStack stack) {
		ResourceLocation owner = ownerFor(stack);
		CrazyDiamondItemRestoration restoration = owner != null ? restorations.get(owner) : null;
		if (restoration == null) {
			return 0;
		}
		try {
			return Math.max(0, restoration.restoreStep(user, crazyDiamond, stack));
		}
		catch (RuntimeException error) {
			dropFailed(owner, error);
			return 0;
		}
	}

	@Nullable
	private static ResourceLocation ownerFor(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		for (Map.Entry<ResourceLocation, CrazyDiamondItemRestoration> entry : restorations.entrySet()) {
			try {
				if (entry.getValue().canRestore(stack)) {
					return entry.getKey();
				}
			}
			catch (RuntimeException error) {
				dropFailed(entry.getKey(), error);
			}
		}
		return null;
	}

	private static synchronized void dropFailed(ResourceLocation owner, RuntimeException error) {
		Map<ResourceLocation, CrazyDiamondItemRestoration> others = new LinkedHashMap<>(restorations);
		if (others.remove(owner) != null) {
			restorations = others;
			JojoMod.getLogger().error("The Crazy Diamond item restoration of {} failed and is not asked again.", owner, error);
		}
	}
}
