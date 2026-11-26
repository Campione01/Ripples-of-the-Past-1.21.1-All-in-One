package rotp.core.subsystems.creature;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderEvent;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderView;
import rotp.core.api.creature.Stance;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceBirthOrders;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * A creature's live orders (attachment {@code jojo_ripples:creature_orders}, saved with it): at most one order of each
 * of the groups MOVEMENT, TARGET and STANCE, any number of modifiers. Their time counts in the creature's own ticks, so
 * stopped time and unloaded chunks spend none, and a reload gives them back where they were.
 */
@ApiStatus.Internal
public final class CreatureOrderState implements INBTSerializable<CompoundTag> {
	private static final Logger LOGGER = LogUtils.getLogger();
	static final int VALIDATE_INTERVAL = 20;
	private static final int FORMAT = 1;
	/** The reasons after which an order a Go to had put aside is given back. */
	private static final Set<OrderEndReason> GIVE_BACK = EnumSet.of(OrderEndReason.COMPLETED, OrderEndReason.EXPIRED,
			OrderEndReason.UNREACHABLE, OrderEndReason.TARGET_LOST, OrderEndReason.CANCELLED);

	@Nullable private final Mob mob;
	private final List<ActiveOrder> orders = new ArrayList<>();
	private long nextSequence = 1L;
	private Stance stance = Stance.NATURAL;

	public CreatureOrderState(IAttachmentHolder holder) {
		this.mob = holder instanceof Mob creature ? creature : null;
	}

	@Nullable
	public static CreatureOrderState existing(Mob mob) {
		return mob.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_ORDERS);
	}

	public static CreatureOrderState get(Mob mob) {
		return mob.getData(ModDataAttachmentTypes.CREATURE_ORDERS);
	}

	public Stance stance() {
		return stance;
	}

	public boolean isEmpty() {
		return orders.isEmpty();
	}

	public List<OrderView> views() {
		List<OrderView> views = new ArrayList<>(orders.size());
		for (ActiveOrder order : orders) {
			views.add(order.view());
		}
		views.sort((a, b) -> Long.compare(a.sequence(), b.sequence()));
		return views;
	}

	public List<ActiveOrder> orders() {
		return List.copyOf(orders);
	}

	@Nullable
	public ActiveOrder find(OrderGroup group) {
		for (ActiveOrder order : orders) {
			if (order.group() == group) {
				return order;
			}
		}
		return null;
	}

	long takeSequence() {
		return nextSequence++;
	}

	/** Starts an order, replacing (or, for a Go to, putting aside) the one of its group. */
	void start(ActiveOrder order) {
		order.mob = mob;
		OrderGroup group = order.group();
		if (group.isExclusive()) {
			ActiveOrder held = find(group);
			if (held != null) {
				if (order.type.pushesMovement()) {
					if (held.type.pushesMovement()) {
						order.under = held.under;
						held.under = null;
						stop(held, OrderEndReason.REPLACED);
					}
					else {
						suspend(held);
						orders.remove(held);
						order.under = held;
					}
				}
				else {
					stop(held, OrderEndReason.REPLACED);
				}
			}
		}
		else if (!order.type.modes().isEmpty()) {
			stopAll(OrderEndReason.REPLACED, held -> held.type == order.type);
		}
		orders.add(order);
		run(order, false);
		refreshStance();
		if (orders.contains(order)) {
			NeoForge.EVENT_BUS.post(new CreatureOrderEvent.Started(mob, order.view()));
		}
	}

	/** Ends an order; one it had put aside comes back when it ended by doing its work or by its time. */
	public void stop(ActiveOrder order, OrderEndReason reason) {
		if (!orders.remove(order)) {
			return;
		}
		finish(order, reason);
		ActiveOrder under = order.under;
		order.under = null;
		if (under != null) {
			if (GoldExperienceBirthOrders.isLifeformProfile(under.profile) && GECreatedLifeformEffect.isPermanent(mob)) {
				dropAside(under, OrderEndReason.UNBONDED);
			}
			else if (GIVE_BACK.contains(reason) && under.isAlive()) {
				under.mob = mob;
				orders.add(under);
				run(under, true);
			}
			else {
				dropAside(under, under.isAlive() ? reason : OrderEndReason.EXPIRED);
			}
		}
		refreshStance();
	}

	/** Ends every order (and every order put aside) that the filter takes. */
	public void stopAll(OrderEndReason reason, Predicate<ActiveOrder> filter) {
		endMatching(reason, filter);
	}

	int endMatching(OrderEndReason reason, Predicate<ActiveOrder> filter) {
		int ended = 0;
		for (ActiveOrder order : List.copyOf(orders)) {
			if (!orders.contains(order)) {
				continue;
			}
			ended += stopMatchingParked(order, reason, filter);
			if (orders.contains(order) && filter.test(order)) {
				stop(order, reason);
				ended++;
			}
		}
		return ended;
	}

	private int stopMatchingParked(ActiveOrder active, OrderEndReason reason, Predicate<ActiveOrder> filter) {
		List<ActiveOrder> matched = new ArrayList<>();
		ActiveOrder above = active;
		while (above.under != null) {
			ActiveOrder aside = above.under;
			if (filter.test(aside)) {
				above.under = aside.under;
				aside.under = null;
				matched.add(aside);
			}
			else {
				above = aside;
			}
		}
		for (ActiveOrder aside : matched) {
			aside.mob = mob;
			finish(aside, reason);
		}
		return matched.size();
	}

	private void dropAside(ActiveOrder aside, OrderEndReason reason) {
		ActiveOrder deeper = aside.under;
		aside.under = null;
		aside.mob = mob;
		finish(aside, reason);
		if (deeper != null) {
			dropAside(deeper, reason);
		}
	}

	private void finish(ActiveOrder order, OrderEndReason reason) {
		if (order.running) {
			order.running = false;
			try {
				order.type.behaviour().stop(order, reason);
			}
			catch (RuntimeException error) {
				LOGGER.error("Creature order {} failed to stop on {}", order.type, mob, error);
			}
		}
		order.releaseAll();
		NeoForge.EVENT_BUS.post(new CreatureOrderEvent.Stopped(mob, order.view(), reason));
	}

	private void suspend(ActiveOrder order) {
		if (order.running) {
			order.running = false;
			try {
				order.type.behaviour().suspend(order);
			}
			catch (RuntimeException error) {
				LOGGER.error("Creature order {} failed to suspend on {}", order.type, mob, error);
			}
		}
		order.releaseAll();
	}

	private void run(ActiveOrder order, boolean resumed) {
		order.running = true;
		refreshStance();
		try {
			order.type.behaviour().start(order, resumed);
		}
		catch (RuntimeException error) {
			LOGGER.error("Creature order {} failed to start on {}", order.type, mob, error);
			stop(order, OrderEndReason.CANCELLED);
		}
	}

	/** One tick of the creature: each order acts, spends a tick of its time, and is checked against its issuer. */
	void tick() {
		if (mob == null || orders.isEmpty()) {
			return;
		}
		if (GECreatedLifeformEffect.isPermanent(mob)) {
			stopAll(OrderEndReason.UNBONDED, order -> GoldExperienceBirthOrders.isLifeformProfile(order.profile));
		}
		for (ActiveOrder order : List.copyOf(orders)) {
			if (!orders.contains(order)) {
				continue;
			}
			order.mob = mob;
			if (!order.running) {
				order.resumeClock();
				run(order, true);
				refreshStance();
				if (!orders.contains(order)) {
					continue;
				}
			}
			OrderEndReason reason;
			try {
				boolean expiredUnloaded = !order.isUnlimited() && order.left <= 0;
				reason = expiredUnloaded ? order.type.behaviour().expire(order) : order.type.behaviour().tick(order);
				if (reason == null && orders.contains(order) && !order.isUnlimited()
						&& (expiredUnloaded || --order.left <= 0)) {
					if (!expiredUnloaded) {
						reason = order.type.behaviour().expire(order);
					}
					if (reason == null) {
						order.left = 1;
					}
				}
			}
			catch (RuntimeException error) {
				LOGGER.error("Creature order {} failed on {}", order.type, mob, error);
				reason = OrderEndReason.CANCELLED;
			}
			if (!orders.contains(order)) {
				continue;
			}
			for (ActiveOrder aside = order.under; aside != null; aside = aside.under) {
				if (!aside.isUnlimited()) {
					aside.left--;
				}
			}
			if (reason == null && (mob.tickCount + order.sequence) % VALIDATE_INTERVAL == 0) {
				reason = validate(order);
			}
			if (reason != null) {
				stop(order, reason);
			}
		}
	}

	@Nullable
	private OrderEndReason validate(ActiveOrder order) {
		Bond bond = CreatureBonds.bondOf(mob);
		if (bond == null || !bond.owner().equals(order.issuer)) {
			return OrderEndReason.UNBONDED;
		}
		CommanderProfile profile = CreatureOrders.profile(order.profile);
		if (profile == null) {
			return OrderEndReason.ISSUER_LOST;
		}
		ServerPlayer issuer = order.issuerPlayer();
		if (issuer != null && !profile.acceptsIssuer(issuer, mob)) {
			return OrderEndReason.ISSUER_LOST;
		}
		return null;
	}

	private void refreshStance() {
		Stance next = Stance.NATURAL;
		ActiveOrder stanceOrder = find(OrderGroup.STANCE);
		if (stanceOrder != null && stanceOrder.running) {
			Stance named = Stance.byId(stanceOrder.param.mode());
			if (named != null) {
				next = named;
			}
		}
		stance = next;
	}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag tag = new CompoundTag();
		tag.putInt("V", FORMAT);
		ListTag list = new ListTag();
		for (ActiveOrder order : orders) {
			list.add(order.save());
		}
		tag.put("Orders", list);
		tag.putLong("NextSeq", nextSequence);
		return tag;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
		for (ActiveOrder order : orders) {
			order.releaseAll();
		}
		orders.clear();
		ListTag list = tag.getList("Orders", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			ActiveOrder order = ActiveOrder.load(list.getCompound(i));
			if (order != null && order.isAlive()) {
				order.mob = mob;
				orders.add(order);
			}
		}
		nextSequence = Math.max(tag.getLong("NextSeq"), 1L);
		for (ActiveOrder order : orders) {
			nextSequence = Math.max(nextSequence, order.sequence + 1L);
		}
		stance = Stance.NATURAL;
		ActiveOrder stanceOrder = find(OrderGroup.STANCE);
		if (stanceOrder != null) {
			Stance named = Stance.byId(stanceOrder.param.mode());
			stance = named != null ? named : Stance.NATURAL;
		}
	}
}
