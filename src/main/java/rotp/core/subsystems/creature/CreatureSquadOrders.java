package rotp.core.subsystems.creature;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.CreatureSquads;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.network.s2c.TrCreatureSquadPacket;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.PacketDistributor;

/** The server side of {@link CreatureSquads}: the squad in the player's CommanderState, his aims turned into orders. */
@ApiStatus.Internal
public final class CreatureSquadOrders {
	private CreatureSquadOrders() {}

	public static List<Mob> members(ServerPlayer player) {
		return members(player, false);
	}

	private static List<Mob> members(ServerPlayer player, boolean dropped) {
		List<Mob> live = new ArrayList<>();
		int limit = CreatureOrders.MAX_CREATURES_PER_ORDER;
		for (Iterator<UUID> ids = CommanderState.get(player).squad().iterator(); ids.hasNext(); ) {
			Entity entity = player.serverLevel().getEntity(ids.next());
			if (entity instanceof Mob mob && mob.isAlive()) {
				CommanderProfile profile = CreaturePanels.profileFor(player, mob);
				if (profile != null) {
					if (live.isEmpty()) {
						limit = capacity(player, profile);
					}
					if (live.size() < limit) {
						live.add(mob);
						continue;
					}
				}
			}
			unlink(entity, player.getUUID());
			ids.remove();
			dropped = true;
		}
		if (dropped) {
			sync(player, live);
		}
		return live;
	}

	private static int capacity(ServerPlayer player, CommanderProfile profile) {
		return Math.min(CreatureOrders.MAX_CREATURES_PER_ORDER, profile.maxCreaturesPerOrder(player));
	}

	public static boolean toggle(ServerPlayer player, Mob creature) {
		CommanderProfile profile = CreaturePanels.profileFor(player, creature);
		if (profile == null) {
			return false;
		}
		List<Mob> live = members(player);
		Set<UUID> squad = CommanderState.get(player).squad();
		if (squad.remove(creature.getUUID())) {
			unlink(creature, player.getUUID());
			live.remove(creature);
			tell(player, Component.translatable(CreatureSquads.REMOVED, creature.getDisplayName(), live.size()));
		}
		else {
			int max = capacity(player, live.isEmpty() ? profile : CreaturePanels.profileFor(player, live.getFirst()));
			if (live.size() >= max) {
				tell(player, OrderResult.refused(CreatureOrders.REFUSED_TOO_MANY).message());
				return false;
			}
			squad.add(creature.getUUID());
			MobControlState.get(creature).squadOwner = player.getUUID();
			live.add(creature);
			tell(player, Component.translatable(CreatureSquads.ADDED, creature.getDisplayName(), live.size(), max));
		}
		sync(player, live);
		return true;
	}

	public static boolean aim(ServerPlayer player, HitResult hit) {
		if (hit instanceof EntityHitResult entityHit) {
			Entity entity = entityHit.getEntity();
			if (entity instanceof Mob mob && CreaturePanels.profileFor(player, mob) != null) {
				toggle(player, mob);
				return true;
			}
			List<Mob> squad = members(player);
			if (squad.isEmpty()) {
				return false;
			}
			if (entity instanceof LivingEntity living) {
				// his own, a friend or himself is guarded; anyone else attacked
				boolean friendly = living == player || CreatureBonds.relation(squad.get(0), living).isFriendly();
				return order(player, squad, friendly ? CoreOrders.GUARD.get() : CoreOrders.ATTACK.get(),
						OrderParam.entity(living));
			}
			return order(player, squad, CoreOrders.GO_TO.get(), OrderParam.position(player.level().dimension(), entity.position()));
		}
		if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
			List<Mob> squad = members(player);
			if (squad.isEmpty()) {
				return false;
			}
			BlockPos to = blockHit.getBlockPos().relative(blockHit.getDirection());
			return order(player, squad, CoreOrders.GO_TO.get(), OrderParam.block(player.level().dimension(), to));
		}
		return false;
	}

	public static void clear(ServerPlayer player) {
		clear(player, player.serverLevel(), true);
	}

	static void clear(ServerPlayer player, @Nullable ServerLevel previousLevel, boolean notify) {
		Set<UUID> squad = CommanderState.get(player).squad();
		if (previousLevel != null) {
			for (UUID id : squad) {
				unlink(previousLevel.getEntity(id), player.getUUID());
			}
		}
		squad.clear();
		if (notify) {
			sync(player, List.of());
		}
	}

	static void removeUnavailable(Mob mob, ServerLevel level) {
		MobControlState state = MobControlState.existing(mob);
		if (state == null || state.squadOwner == null) {
			return;
		}
		UUID owner = state.squadOwner;
		state.squadOwner = null;
		if (CreatureBonds.ownerEntity(level, owner) instanceof ServerPlayer player
				&& CommanderState.get(player).squad().remove(mob.getUUID())) {
			members(player, true);
		}
	}

	private static void unlink(@Nullable Entity member, UUID owner) {
		if (member instanceof Mob mob) {
			MobControlState state = MobControlState.existing(mob);
			if (state != null && owner.equals(state.squadOwner)) {
				state.squadOwner = null;
			}
		}
	}

	private static boolean order(ServerPlayer player, List<Mob> squad, CreatureOrderType type, OrderParam param) {
		Component refusal = CreatureOrders.issue(player, squad, type, param).message();
		if (refusal != null) {
			tell(player, refusal);
		}
		return true;
	}

	private static void tell(ServerPlayer player, Component message) {
		player.displayClientMessage(message, true);
	}

	private static void sync(ServerPlayer player, List<Mob> live) {
		PacketDistributor.sendToPlayer(player, new TrCreatureSquadPacket(live.stream().mapToInt(Entity::getId).toArray()));
	}
}
