package rotp.core.subsystems.entity_puppetcontrol.mob;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Whom a creature may hurt while somebody steers it: nobody its guide may not hurt with their own hands. The one who fought
 * is still the creature, so whoever is hurt turns on it. Server thread.
 */
public final class SteeredHarm {
	/** On what a steered creature let fly: whose doing it is, also when it hits after the creature is its own again. */
	private static final String GUIDE_KEY = JojoMod.MOD_ID + ":steered_by";
	private static final int LONGEST_OWNER_CHAIN = 4;

	private SteeredHarm() {}

	public static boolean mayHarm(LivingEntity guide, LivingEntity victim) {
		LivingEntity being = StandUtil.getStandUser(victim);
		if (being == guide) {
			return false;
		}
		if (being instanceof Player other) {
			return !(guide instanceof Player player) || player.canHarmPlayer(other);
		}
		return !(being instanceof Mob creature)
				|| !CreatureBonds.isBondedTo(creature, guide.getUUID())
						&& !(guide instanceof ServerPlayer player && isOfSomebodyTheyMayNotFight(player, creature));
	}

	/**
	 * Another player's creature is a way to hurt them: where they may not be fought it is left alone, also while they are away.
	 */
	public static boolean isOfSomebodyTheyMayNotFight(ServerPlayer player, Mob creature) {
		UUID owner = CreatureBonds.ownerOf(creature);
		if (owner == null || owner.equals(player.getUUID())) {
			return false;
		}
		ServerPlayer ownerPlayer = player.server.getPlayerList().getPlayer(owner);
		if (ownerPlayer != null) {
			return !player.canHarmPlayer(ownerPlayer);
		}
		return CreatureBonds.ownerEntity(player.serverLevel(), owner) == null && !player.server.isPvpAllowed();
	}

	/** Remembers on something a creature let fly who steers that creature. */
	static void mark(Entity shot, LivingEntity guide) {
		shot.getPersistentData().putUUID(GUIDE_KEY, guide.getUUID());
	}

	/** Who steers the creature behind a blow, a shot, a cloud or a summoned helper; null when nobody does. */
	@Nullable
	static LivingEntity guideBehind(ServerLevel level, @Nullable Entity cause) {
		Entity entity = cause;
		for (int depth = 0; entity != null && depth < LONGEST_OWNER_CHAIN; depth++) {
			SteeredMob steered = SteeredMob.of(entity);
			if (steered != null) {
				return steered.guide();
			}
			if (!(entity instanceof TraceableEntity shot)) {
				return null;
			}
			if (entity.getPersistentData().hasUUID(GUIDE_KEY)) {
				return level.getServer().getPlayerList().getPlayer(entity.getPersistentData().getUUID(GUIDE_KEY));
			}
			entity = shot.getOwner();
		}
		return null;
	}
}
