package rotp.addons.justice;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;

/** Server-only Justice disguise and merchant session state; call on the logical server thread. */
public final class JusticeDisguise {
	private static final int TARGET_INTERVAL = 10;
	private static final double RADIUS_SQR = JusticeFogPuppet.RADIUS * JusticeFogPuppet.RADIUS;
	private static final Map<MinecraftServer, ServerState> SERVERS = new IdentityHashMap<>();

	private JusticeDisguise() {}

	public enum Mode { NONE, VILLAGER, ZOMBIE }

	public static Mode getMode(Player player) {
		if (!(player instanceof ServerPlayer caster)) return Mode.NONE;
		ServerState state = SERVERS.get(caster.server);
		return state == null ? Mode.NONE : state.modes.getOrDefault(caster.getUUID(), Mode.NONE);
	}

	/** Caller checks Fog and sends the resulting mode to interested clients. */
	public static Mode cycle(ServerPlayer caster) {
		Mode next = switch (getMode(caster)) {
			case NONE -> Mode.VILLAGER;
			case VILLAGER -> Mode.ZOMBIE;
			case ZOMBIE -> Mode.NONE;
		};
		if (next == Mode.NONE) {
			clear(caster);
		}
		else {
			ServerState state = SERVERS.computeIfAbsent(caster.server, ignored -> new ServerState());
			state.modes.put(caster.getUUID(), next);
			// The donor forgot the villagers it had priced down whenever the mode moved on from Villager.
			if (next != Mode.VILLAGER) state.discounted.remove(caster.getUUID());
			if (next == Mode.ZOMBIE) endTradesOf(state, caster);
		}
		return next;
	}

	/** Called on Fog off, caster death, or logout. Normal recall does not clear a disguise. */
	public static void clear(ServerPlayer caster) {
		ServerState state = SERVERS.get(caster.server);
		if (state == null) return;
		state.modes.remove(caster.getUUID());
		state.discounted.remove(caster.getUUID());
		state.releasedFromDisguise.remove(caster.getUUID());
		state.targetChanges.values().removeIf(changes -> {
			changes.applied.remove(caster.getUUID());
			return changes.applied.isEmpty();
		});
		endTradesOf(state, caster);
		if (state.modes.isEmpty() && state.trades.isEmpty() && state.discounted.isEmpty()) SERVERS.remove(caster.server);
	}

	/** Clears the departing server's state after its normal logout callbacks. */
	public static void clearServer(MinecraftServer server) {
		ServerState state = SERVERS.remove(server);
		if (state != null) state.trades.forEach(JusticeDisguise::restore);
	}

	/** One player post-tick call; the donor ran the same ten-tick scan from two events. */
	public static void tick(ServerPlayer caster) {
		Mode mode = getMode(caster);
		ServerLevel level = caster.serverLevel();
		if (mode == Mode.NONE || level.getGameTime() % TARGET_INTERVAL != 0) return;
		ServerState state = SERVERS.get(caster.server);
		UUID owner = caster.getUUID();
		var area = caster.getBoundingBox().inflate(JusticeFogPuppet.RADIUS);
		for (Monster mob : level.getEntitiesOfClass(Monster.class, area,
				entity -> entity.isAlive() && entity.getTarget() == caster && caster.distanceToSqr(entity) <= RADIUS_SQR)) {
			if (!state.isReleased(owner, mob)) setDisguiseTarget(state, owner, mob, null);
		}
		for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class, area,
				entity -> entity.isAlive() && caster.distanceToSqr(entity) <= RADIUS_SQR)) {
			if (state.isReleased(owner, golem)) continue;
			if (mode == Mode.ZOMBIE) setDisguiseTarget(state, owner, golem, caster);
			else if (golem.getTarget() == caster) setDisguiseTarget(state, owner, golem, null);
		}
	}

	public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
		if (event.getEntity() instanceof Monster monster && monster.level() instanceof ServerLevel
				&& event.getNewAboutToBeSetTarget() instanceof ServerPlayer player && getMode(player) != Mode.NONE) {
			ServerState state = SERVERS.get(player.server);
			UUID owner = player.getUUID();
			if (state.isReleased(owner, monster)) return;
			rememberTargetChange(state, owner, monster, monster.getTarget(), player, null);
			event.setNewAboutToBeSetTarget(null);
		}
	}

	private static void setDisguiseTarget(ServerState state, UUID owner, Mob mob, LivingEntity target) {
		LivingEntity before = mob.getTarget();
		mob.setTarget(target);
		if (before != target && mob.getTarget() == target) {
			rememberTargetChange(state, owner, mob, before, before, target);
		}
	}

	private static void rememberTargetChange(ServerState state, UUID owner, Mob mob, LivingEntity before,
			LivingEntity original, LivingEntity appliedTarget) {
		TargetChanges changes = state.targetChanges.get(mob);
		if (changes == null || changes.latest() != before) {
			changes = new TargetChanges(original);
			state.targetChanges.put(mob, changes);
		}
		changes.applied.remove(owner);
		changes.applied.put(owner, appliedTarget);
	}

	static void releaseTarget(LivingEntity target, Predicate<UUID> protectedOwner) {
		if (!(target instanceof Mob mob)) return;
		ServerState state = stateOf(target);
		if (state == null) return;
		TargetChanges changes = state.targetChanges.get(mob);
		if (changes != null) {
			LivingEntity last = changes.latest();
			if (mob.getTarget() != last) {
				state.targetChanges.remove(mob);
			}
			else if (changes.applied.keySet().removeIf(owner -> {
				if (protectedOwner.test(owner)) return false;
				state.releasedFromDisguise.computeIfAbsent(owner, ignored -> new HashSet<>()).add(mob.getUUID());
				return true;
			})) {
				LivingEntity restored = changes.latest();
				if (changes.applied.isEmpty()) state.targetChanges.remove(mob);
				if (restored != last) {
					mob.setTarget(restored != null && restored.isAlive() && restored.level() == mob.level() ? restored : null);
				}
			}
		}
		if (target instanceof Villager villager) {
			Trade trade = state.trades.get(villager);
			if (trade != null && !protectedOwner.test(trade.caster.getUUID())) {
				endTrade(villager);
				if (villager.getTradingPlayer() == trade.caster && trade.caster.containerMenu instanceof MerchantMenu menu) {
					trade.caster.sendMerchantOffers(menu.containerId, villager.getOffers(), villager.getVillagerData().getLevel(),
							villager.getVillagerXp(), villager.showProgressBar(), villager.canRestock());
				}
			}
		}
	}

	public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
		if (!(event.getEntity() instanceof Mob mob)) return;
		ServerState state = stateOf(mob);
		if (state == null) return;
		state.targetChanges.remove(mob);
		if (mob instanceof Villager villager) {
			endTrade(villager);
			state.discounted.values().forEach(byVillager -> byVillager.remove(villager));
		}
	}

	/** Called only after vanilla assigns the actual customer, before it sends the quote. */
	public static void beginTrade(Villager villager, Player customer) {
		if (!(customer instanceof ServerPlayer caster) || villager.level() != caster.level()
				|| villager.getTradingPlayer() != caster || getMode(caster) != Mode.VILLAGER) return;
		ServerState state = SERVERS.get(caster.server);
		if (state.trades.containsKey(villager)) return;
		// The donor priced each offer down once per caster, until the mode moved on from Villager.
		Set<MerchantOffer> priced = state.discounted.computeIfAbsent(caster.getUUID(), ignored -> new IdentityHashMap<>())
				.computeIfAbsent(villager, ignored -> Collections.newSetFromMap(new IdentityHashMap<>()));
		Map<MerchantOffer, Integer> applied = new IdentityHashMap<>();
		for (MerchantOffer offer : villager.getOffers()) {
			if (!priced.add(offer)) continue;
			int discount = Math.max(1, offer.getBaseCostA().getCount() / 4);
			applied.put(offer, discount);
			offer.addToSpecialPriceDiff(-discount);
		}
		if (!applied.isEmpty()) state.trades.put(villager, new Trade(caster, applied));
	}

	/** Called before the old customer is replaced or cleared by vanilla. */
	public static void endTrade(Villager villager) {
		ServerState state = stateOf(villager);
		if (state == null) return;
		Trade trade = state.trades.remove(villager);
		if (trade != null) restore(villager, trade);
	}

	/** The caster whose discount this villager's session carries, if any. */
	public static UUID tradeCasterOf(Villager villager) {
		ServerState state = stateOf(villager);
		Trade trade = state == null ? null : state.trades.get(villager);
		return trade == null ? null : trade.caster.getUUID();
	}

	/** Native offer serialization includes specialPrice; never persist our session delta. */
	public static void saveWithoutTradeDiscount(Villager villager, Runnable save) {
		ServerState state = stateOf(villager);
		Trade trade = state == null ? null : state.trades.get(villager);
		if (trade == null || trade.suspended || villager.getTradingPlayer() != trade.caster) {
			save.run();
			return;
		}
		trade.suspended = true;
		adjust(villager, trade, 1);
		try {
			save.run();
		}
		finally {
			trade.suspended = false;
			if (state.trades.get(villager) == trade && villager.getTradingPlayer() == trade.caster) {
				adjust(villager, trade, -1);
			}
		}
	}

	private static ServerState stateOf(LivingEntity entity) {
		return entity.level() instanceof ServerLevel level ? SERVERS.get(level.getServer()) : null;
	}

	private static void endTradesOf(ServerState state, ServerPlayer caster) {
		var trades = state.trades.entrySet().iterator();
		while (trades.hasNext()) {
			var entry = trades.next();
			if (!entry.getValue().caster.getUUID().equals(caster.getUUID())) continue;
			restore(entry.getKey(), entry.getValue());
			trades.remove();
		}
	}

	private static void restore(Villager villager, Trade trade) {
		if (!trade.suspended && villager.getTradingPlayer() == trade.caster) adjust(villager, trade, 1);
	}

	private static void adjust(Villager villager, Trade trade, int sign) {
		var offers = villager.getOffers();
		trade.applied.forEach((offer, discount) -> {
			if (offers.stream().anyMatch(current -> current == offer)) offer.addToSpecialPriceDiff(sign * discount);
		});
	}

	private static final class ServerState {
		private final Map<UUID, Mode> modes = new HashMap<>();
		private final Map<Villager, Trade> trades = new IdentityHashMap<>();
		private final Map<UUID, Map<Villager, Set<MerchantOffer>>> discounted = new HashMap<>();
		private final Map<Mob, TargetChanges> targetChanges = new IdentityHashMap<>();
		private final Map<UUID, Set<UUID>> releasedFromDisguise = new HashMap<>();

		private boolean isReleased(UUID owner, Mob mob) {
			return releasedFromDisguise.getOrDefault(owner, Set.of()).contains(mob.getUUID());
		}
	}

	private static final class TargetChanges {
		private final LivingEntity original;
		private final LinkedHashMap<UUID, LivingEntity> applied = new LinkedHashMap<>();

		private TargetChanges(LivingEntity original) {
			this.original = original;
		}

		private LivingEntity latest() {
			return applied.isEmpty() ? original : applied.sequencedValues().getLast();
		}
	}

	private static final class Trade {
		private final ServerPlayer caster;
		private final Map<MerchantOffer, Integer> applied;
		private boolean suspended;

		private Trade(ServerPlayer caster, Map<MerchantOffer, Integer> applied) {
			this.caster = caster;
			this.applied = applied;
		}
	}
}
