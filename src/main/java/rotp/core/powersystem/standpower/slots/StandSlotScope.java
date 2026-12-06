package rotp.core.powersystem.standpower.slots;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.entityattachment.DataEventListeners;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * While code runs for a Stand in an extra slot, PowerClass.STAND answers that slot's power for its host: the slot power's
 * tick, its Stand entity's tick, hurt and render, a transition of the slot, StandSlots#inSlot. Any other entity, and any
 * code outside, sees nothing change. One stack per thread (the server and the client each run their own); the counter
 * lets a lookup that no slot scope surrounds return after one read.
 */
@ApiStatus.Internal
public final class StandSlotScope {
	private static final AtomicInteger OPEN = new AtomicInteger();
	private static final ThreadLocal<ArrayDeque<Entry>> STACK = ThreadLocal.withInitial(ArrayDeque::new);

	private record Entry(LivingEntity host, StandPower power) {}

	private StandSlotScope() {}

	/** The power a scope gives for this entity, the innermost one first; null outside every scope. */
	@Nullable
	public static StandPower powerFor(@Nullable LivingEntity entity) {
		if (OPEN.get() == 0 || entity == null) {
			return null;
		}
		for (Iterator<Entry> it = STACK.get().iterator(); it.hasNext();) {
			Entry entry = it.next();
			if (entry.host == entity) {
				return entry.power;
			}
		}
		return null;
	}

	public static void run(LivingEntity host, StandPower power, Runnable work) {
		push(host, power);
		try {
			work.run();
		}
		finally {
			pop();
		}
	}

	public static <T> T call(LivingEntity host, StandPower power, Supplier<T> work) {
		push(host, power);
		try {
			return work.get();
		}
		finally {
			pop();
		}
	}

	/** The scope as a try-with-resources, for work that cannot be a lambda; close it on the thread that opened it. */
	public static Open open(LivingEntity host, StandPower power) {
		push(host, power);
		return StandSlotScope::pop;
	}

	@FunctionalInterface
	public interface Open extends AutoCloseable {
		@Override
		void close();
	}

	/** Runs the work as code of the Stand entity's slot when it is a Stand of an extra slot, plainly otherwise. */
	public static void runForEntity(Entity entity, Runnable work) {
		StandPower power = slotPowerOf(entity);
		LivingEntity host = power != null ? power.getUser() : null;
		if (host != null) {
			run(host, power, work);
		}
		else {
			work.run();
		}
	}

	/** Ticks an entity's attached data (EventHandler), a Stand of an extra slot's as code of its slot. */
	public static void tickData(Entity entity, DataEventListeners data) {
		StandPower power = slotPowerOf(entity);
		LivingEntity host = power != null ? power.getUser() : null;
		if (host == null) {
			data.onTick();
			return;
		}
		push(host, power);
		try {
			data.onTick();
		}
		finally {
			pop();
		}
	}

	@Nullable
	private static StandPower slotPowerOf(Entity entity) {
		return entity instanceof StandEntity stand ? stand.getSlotPower() : null;
	}

	private static void push(LivingEntity host, StandPower power) {
		STACK.get().push(new Entry(host, power));
		OPEN.incrementAndGet();
	}

	private static void pop() {
		STACK.get().pop();
		OPEN.decrementAndGet();
	}

	/** Whether this thread is inside any scope; for tests. */
	public static boolean isEmpty() {
		return OPEN.get() == 0 || STACK.get().isEmpty();
	}
}
