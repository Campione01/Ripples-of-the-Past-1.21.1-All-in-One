package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.history.ProofItems;
import rotp.core.api.history.StandHands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.SummonedStand;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.StandProofHistory;

import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A Stand that is out is a manifestation of its user, not saved data: a rewind calls it back before it replaces the
 * user and calls it out again afterwards if it was out at the mark. The one called out is another object, so what a Stand
 * holds is taken from the first and given to the second.
 */
public final class StandLinks {
	private StandLinks() {}

	public static boolean isOut(LivingEntity user) {
		StandPower power = StandPower.get(user);
		return power != null && power.hasPower() && power.isSummoned();
	}

	/**
	 * Lets an entity read saved data with its Stand out: the data brings a Stand power that knows nothing of it. The Stand
	 * stays its user's, unless the data names another type; then it is called back.
	 */
	public static <T> T keepingOut(Entity entity, Supplier<T> load) {
		LivingEntity user = entity instanceof LivingEntity living ? living : null;
		StandPower previous = user != null ? StandPower.get(user) : null;
		SummonedStand summoned = previous != null ? previous.getSummonedStand() : null;
		StandType type = previous != null ? previous.getPowerType() : null;
		try {
			return load.get();
		}
		finally {
			StandPower restored = user != null ? StandPower.get(user) : null;
			if (summoned != null && restored != previous) {
				if (restored != null && restored.getPowerType() == type) {
					restored.setSummonedStand(summoned);
				}
				else if (type != null) {
					type.forceUnsummon(user, previous);
				}
			}
		}
	}

	@Nullable
	private static StandEntity standOf(LivingEntity user) {
		StandPower power = StandPower.get(user);
		return power != null ? power.getSummonedStandEntity() : null;
	}

	/** What the user's Stand holds; nothing if none is out. */
	public static StandHands handsOf(LivingEntity user) {
		return StandHands.of(standOf(user));
	}

	/**
	 * Calls a Stand back. Nothing it holds falls: it is the caller's to give back, with {@link #giveHands} or
	 * {@link #returnHands}.
	 *
	 * @return what it held; null if none was out
	 */
	@Nullable
	public static StandHands recall(LivingEntity user) {
		if (!isOut(user)) {
			return null;
		}
		StandHands held = handsOf(user);
		StandHands.EMPTY.giveTo(standOf(user), user.registryAccess(), ProofItems.GO_BACK);
		StandPower power = StandPower.get(user);
		power.getPowerType().forceUnsummon(user, power);
		return held;
	}

	public static void callOut(LivingEntity user) {
		StandPower power = StandPower.get(user);
		if (power != null && power.hasPower() && !power.isSummoned()) {
			power.getPowerType().summon(user, power);
		}
	}

	/** Takes a rewind back: the user's Stand holds exactly this again. What finds no hand is the user's. */
	public static void giveHands(LivingEntity user, StandHands held) {
		give(user, held.giveTo(standOf(user), user.registryAccess(), ProofItems.GO_BACK));
	}

	/**
	 * Gives the Stand of somebody who went back what it held then, and nothing else. Only the items proof against Stands
	 * stay: those of the mark do not come back, and those that the recalled Stand held are in its hands again. What finds
	 * no hand is the user's.
	 *
	 * @param recalled what {@link #recall} said; empty if none was out
	 */
	public static void returnHands(LivingEntity user, StandHands then, StandHands recalled) {
		StandEntity stand = standOf(user);
		HolderLookup.Provider registries = user.registryAccess();
		List<ItemStack> over = new ArrayList<>();
		recalled.giveTo(stand, registries, ProofItems.GO_BACK)
				.forEach(stack -> over.addAll(StandProofHistory.looseStacks(stack)));
		over.addAll(then.giveTo(stand, registries, ProofItems.STAY));
		give(user, over);
	}

	private static void give(LivingEntity user, List<ItemStack> stacks) {
		List<ItemStack> noRoom = new ArrayList<>(stacks);
		if (user instanceof Player player) {
			noRoom.removeIf(stack -> {
				player.getInventory().add(stack);
				return stack.isEmpty();
			});
		}
		Leftovers.lay((ServerLevel) user.level(), user.position(), noRoom);
	}
}
