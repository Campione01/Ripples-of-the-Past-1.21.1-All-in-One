package rotp.core.api.creature;

import java.util.List;

import rotp.core.subsystems.creature.CreatureSquadOrders;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.HitResult;

/**
 * A player's squad (the Order ability, 指令): creatures of his he picked in the world, which his next aim orders all at
 * once. Aimed at a creature he may order, the aim adds it to the squad or takes it out; aimed at another being, the
 * squad attacks it (guards it when it is his, a friend or himself); aimed at a block, the squad goes there. Each order
 * goes through {@link CreatureOrders#issue}, with all its checks. Kept on the server while he is online (never saved)
 * and shown to him alone; at most as many creatures as the profile of the first one orders at once. Server only.
 */
public final class CreatureSquads {
	/** How far an aim reaches, in blocks: as far as an order's target may be. */
	public static final double REACH = CreatureOrders.MAX_PARAM_DISTANCE;
	public static final String ADDED = "jojo_ripples.squad.added";
	public static final String REMOVED = "jojo_ripples.squad.removed";

	private CreatureSquads() {}

	/** His squad's creatures alive in his level, in the order he picked them (the others are dropped from it). */
	public static List<Mob> members(ServerPlayer player) {
		return CreatureSquadOrders.members(player);
	}

	/**
	 * What his aim does (an entity hit, a block hit, or a miss); false when it did nothing: a miss, or no squad and no
	 * creature of his aimed at (his client then opens the follower panel). What it did is told on his action bar.
	 */
	public static boolean aim(ServerPlayer player, HitResult hit) {
		return CreatureSquadOrders.aim(player, hit);
	}

	/** Adds his creature to the squad, or takes it out when it is in; false when it may not join (not his, too many). */
	public static boolean toggle(ServerPlayer player, Mob creature) {
		return CreatureSquadOrders.toggle(player, creature);
	}

	public static void clear(ServerPlayer player) {
		CreatureSquadOrders.clear(player);
	}
}
