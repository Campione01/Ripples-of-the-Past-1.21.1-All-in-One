package rotp.core.client.sound.resolvebgm;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * Minecraft's Music slider held at 0 while Resolve music plays: the Resolve OST, or its preview on the settings screen.
 * The slider is a persisted option, so the volume found when the first holder came is the one put back when the last
 * one leaves, and a second holder can never take the first one's 0 for the volume to come back to. A holder that
 * holds twice is still one holder; letting go of what was never held does nothing.
 */
public final class MusicHold {
	private final DoubleSupplier read;
	private final DoubleConsumer write;
	private final Set<Object> holders = Collections.newSetFromMap(new IdentityHashMap<>());
	private double found;

	public MusicHold(DoubleSupplier read, DoubleConsumer write) {
		this.read = read;
		this.write = write;
	}

	public void hold(Object holder) {
		boolean first = holders.isEmpty();
		if (holders.add(holder) && first) {
			found = read.getAsDouble();
			write.accept(0.0D);
		}
	}

	public void release(Object holder) {
		if (holders.remove(holder) && holders.isEmpty()) {
			write.accept(found);
		}
	}

	public boolean holds(Object holder) {
		return holders.contains(holder);
	}
}
