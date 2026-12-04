package rotp.core.client.rendertype;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Hands out a distinct instance for every use within a frame, and the same instances again in later frames. Whoever keys
 * its own storage by instance identity (Iris keeps a vertex buffer per render type and frees it only after ten seconds
 * unused) then keeps one entry per use instead of gaining a new one every frame.
 */
final class FrameScopedPool<K, T> {
	/** Uses of one key within a frame beyond this get fresh, unpooled instances. */
	static final int MAX_PER_KEY = 256;
	/** Frames a key may go unused before its instances are dropped. */
	static final int IDLE_FRAMES = 600;
	/**
	 * With no frame begun for this long (a screen that draws a Stand with no level behind it never begins one), the pool is
	 * dropped and every use gets a fresh, unpooled instance until the next frame begins.
	 */
	static final long STALE_NANOS = 1_000_000_000L;

	private final Function<K, T> factory;
	private final LongSupplier clock;
	private final Map<K, Slot<T>> slots = new HashMap<>();
	private long frame;
	private long frameStart;
	private boolean framed;

	FrameScopedPool(Function<K, T> factory) {
		this(factory, System::nanoTime);
	}

	FrameScopedPool(Function<K, T> factory, LongSupplier clock) {
		this.factory = Objects.requireNonNull(factory, "factory");
		this.clock = Objects.requireNonNull(clock, "clock");
	}

	T acquire(K key) {
		if (!framed || clock.getAsLong() - frameStart > STALE_NANOS) {
			framed = false;
			slots.clear();
			return create(key);
		}
		Slot<T> slot = slots.computeIfAbsent(key, ignored -> new Slot<>());
		slot.lastFrame = frame;
		if (slot.next < slot.items.size()) {
			return slot.items.get(slot.next++);
		}
		T created = create(key);
		if (slot.items.size() < MAX_PER_KEY) {
			slot.items.add(created);
			slot.next++;
		}
		return created;
	}

	private T create(K key) {
		return Objects.requireNonNull(factory.apply(key), "pooled instance");
	}

	/** Call only once nothing handed out in the previous frame is still waiting to be drawn. */
	void beginFrame() {
		frame++;
		frameStart = clock.getAsLong();
		framed = true;
		Iterator<Slot<T>> iterator = slots.values().iterator();
		while (iterator.hasNext()) {
			Slot<T> slot = iterator.next();
			if (frame - slot.lastFrame > IDLE_FRAMES) {
				iterator.remove();
			}
			else {
				slot.next = 0;
			}
		}
	}

	int pooledInstances() {
		int count = 0;
		for (Slot<T> slot : slots.values()) {
			count += slot.items.size();
		}
		return count;
	}

	private static final class Slot<T> {
		private final List<T> items = new ArrayList<>();
		private int next;
		private long lastFrame;
	}
}
