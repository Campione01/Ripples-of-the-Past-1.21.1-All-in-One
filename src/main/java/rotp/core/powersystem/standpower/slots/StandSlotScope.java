package rotp.core.powersystem.standpower.slots;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.world.entity.LivingEntity;

/**
 * While code runs for a Stand in an extra slot, PowerClass.STAND answers that slot's power for its host: the slot power's
 * tick, a transition of the slot, StandSlots#inSlot. Any other entity, and any code outside, sees nothing change. One
 * stack per thread (the server and the client each run their own); the counter lets a lookup that no slot scope
 * surrounds return after one read.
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
