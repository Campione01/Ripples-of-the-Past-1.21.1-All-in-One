package rotp.core.subsystems.creature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CreatureAim;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What a player's follower panel asks of the server (ClFollowerPanelPacket), answered to him alone: his rows, a
 * follower's panel, settings, orders and their cancel, a permanent row taken off. Everything goes through the same checks as any other way of
 * asking; rows are built only for his own followers, and only as often as {@link #ASK_INTERVAL} allows when merely
 * asked for.
 */
@ApiStatus.Internal
public final class FollowerPanelRequests {
	/** A panel's rows are built at most once in this many ticks for one player, unless he changed something. */
	public static final int ASK_INTERVAL = 10;
	public static final String FORGOTTEN = "jojo_ripples.followers.forgotten";

	private FollowerPanelRequests() {}

	/** His overall panel's rows, nearest first. */
	public static void list(ServerPlayer player) {
		list(player, ClFollowerPanelPacket.NO_AIM);
	}

	public static void list(ServerPlayer player, int aimedEntityId) {
		long now = player.level().getGameTime();
		CommanderState state = CommanderState.get(player);
		Entity aimed = aimedEntityId != ClFollowerPanelPacket.NO_AIM ? player.serverLevel().getEntity(aimedEntityId) : null;
		if (!CreatureAim.isPanelTarget(player, aimed)) {
			aimed = null;
		}
		state.setPanelAim(aimed != null ? aimed.getUUID() : null, now);
		if (state.askPanel(now, ASK_INTERVAL)) {
			answer(player, true, CreaturePanels.rowsOf(player), null, false, aimed);
		}
	}

	/** The rows of these followers of his (a follower's own panel). */
	public static void rows(ServerPlayer player, Collection<UUID> creatures) {
		if (CommanderState.get(player).askPanel(player.level().getGameTime(), ASK_INTERVAL)) {
			answer(player, false, rowsOf(player, loaded(player, creatures)), null, false);
		}
	}

	public static void open(ServerPlayer player, Collection<UUID> creatures) {
		List<Mob> found = loaded(player, creatures);
		if (found.isEmpty() || !CreaturePanels.open(player, found.get(0))) {
			OrderResult refused = OrderResult.refused(found.isEmpty() ? CreatureOrders.REFUSED_NO_CREATURE
					: CreatureOrders.REFUSED_NOT_OWNER);
			answer(player, false, List.of(), refused.message(), true);
			return;
		}
		// after the menu: the page that just opened has its row without waiting for its first ask
		answer(player, false, rowsOf(player, found.subList(0, 1)), null, false);
	}

	public static void settings(ServerPlayer player, Collection<UUID> creatures, @Nullable Boolean follow,
			@Nullable FollowerMode mode) {
		List<Mob> found = loaded(player, creatures);
		OrderResult result = CreaturePanels.setSettings(player, found, follow, mode);
		answer(player, false, rowsOf(player, found), result.message(), !result.isOrdered());
	}

	public static void order(ServerPlayer player, Collection<UUID> creatures, CreatureOrderType type, OrderParam param) {
		if (param.entityId() != null) {
			Entity target = param.resolveEntity(player.serverLevel());
			UUID aimed = CommanderState.get(player).panelAim(player.level().getGameTime());
			if (!(target instanceof Player) && (!param.entityId().equals(aimed) || !CreatureAim.isPanelTarget(player, target))) {
				refuse(player, CreatureOrders.REFUSED_NO_TARGET);
				return;
			}
		}
		List<Mob> found = loaded(player, creatures);
		OrderResult result = CreatureOrders.issue(player, found, type, param);
		answer(player, false, rowsOf(player, found), result.message(), !result.isOrdered());
	}

	public static void refuse(ServerPlayer player, String reason) {
		answer(player, false, List.of(), OrderResult.refused(reason).message(), true);
	}

	/** Cancels the order (every order he gave it, with none named) on each of these followers. */
	public static void cancel(ServerPlayer player, Collection<UUID> creatures, @Nullable ResourceLocation order) {
		List<Mob> found = loaded(player, creatures);
		for (Mob creature : found) {
			CreatureOrders.cancel(player, creature, order);
		}
		answer(player, false, rowsOf(player, found), null, false);
	}

	/** Takes a row off his panel (a permanent lifeform: CreaturePanels#forget), the creature left as it is. */
	public static void forget(ServerPlayer player, Collection<UUID> creatures) {
		if (creatures.isEmpty() || !CreaturePanels.forget(player, creatures.iterator().next())) {
			refuse(player, CreatureOrders.REFUSED_NO_CREATURE);
			return;
		}
		// the whole list, which no longer has it
		answer(player, true, CreaturePanels.rowsOf(player), Component.translatable(FORGOTTEN), false);
	}

	// the named creatures alive in his level; the others (unloaded, elsewhere, gone) take nothing
	private static List<Mob> loaded(ServerPlayer player, Collection<UUID> creatures) {
		List<Mob> found = new ArrayList<>();
		for (UUID id : creatures) {
			if (player.serverLevel().getEntity(id) instanceof Mob mob && mob.isAlive() && !found.contains(mob)) {
				found.add(mob);
			}
		}
		return found;
	}

	// only his own followers' rows: a row tells where a creature is and what it does
	private static List<FollowerRow> rowsOf(ServerPlayer player, List<Mob> creatures) {
		List<FollowerRow> rows = new ArrayList<>();
		for (Mob creature : creatures) {
			if (CreatureBonds.isBondedTo(creature, player.getUUID()) && rows.size() < FollowerRosters.MAX_ROWS) {
				rows.add(CreaturePanels.rowOf(player, creature));
			}
		}
		return rows;
	}

	private static void answer(ServerPlayer player, boolean full, List<FollowerRow> rows, @Nullable Component notice,
			boolean refused) {
		UUID id = CommanderState.get(player).panelAim(player.level().getGameTime());
		Entity aimed = id == null ? null : player.serverLevel().getEntity(id);
		answer(player, full, rows, notice, refused, CreatureAim.isPanelTarget(player, aimed) ? aimed : null);
	}

	private static void answer(ServerPlayer player, boolean full, List<FollowerRow> rows, @Nullable Component notice,
			boolean refused, @Nullable Entity aimed) {
		TrFollowerRosterPacket.Aimed target = aimed == null ? null : new TrFollowerRosterPacket.Aimed(aimed.getUUID(),
				aimed.getId(), BuiltInRegistries.ENTITY_TYPE.getKey(aimed.getType()), aimed.getName());
		PacketDistributor.sendToPlayer(player, new TrFollowerRosterPacket(full, rows, notice, refused, target));
	}
}
