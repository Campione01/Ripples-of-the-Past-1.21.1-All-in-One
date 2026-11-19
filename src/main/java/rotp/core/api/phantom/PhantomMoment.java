package rotp.core.api.phantom;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A recorded moment of one subject, to be shown as a phantom before it comes again (Bites the Dust's fate, DESIGN-btd
 * 12.7 and 13): the clientbound packets of each tick of its clip, as {@link PacketBytes} wrote them.
 *
 * @param subject who it is of (a creature's or a player's UUID), for the viewer's choice of the nearest
 * @param dimension where it was recorded; a viewer in another level is not shown it
 * @param place where the subject stood at the moment, the phantom's place for the nearest-first choice
 * @param profile a player's game profile (name, skin properties), so that his phantom can be drawn when he is far from the
 *        viewer or offline; null for any other subject
 * @param ticks one entry a tick, each the packets of that tick; the first holds the subject's add packet and its synced
 *        data. Entity ids stay as recorded: the client's phantom world answers every lookup made while a clip is applied
 *        with its phantoms only, so an old id never touches a live entity. The game's own packets only: a mod's payload
 *        (ClientboundCustomPayloadPacket) in a tick is left out on the client
 * @param momentTick the index in ticks of the moment itself (20 for a node's clip: 20 ticks before, the moment, up to 5
 *        after)
 */
public record PhantomMoment(UUID subject, ResourceKey<Level> dimension, Vec3 place, @Nullable GameProfile profile,
		List<byte[]> ticks, int momentTick) {
	/** The most ticks one moment carries. */
	public static final int MAX_TICKS = 64;
	/** The most bytes of one tick. */
	public static final int MAX_TICK_BYTES = 1 << 18;

	public PhantomMoment {
		Objects.requireNonNull(subject, "subject");
		Objects.requireNonNull(dimension, "dimension");
		Objects.requireNonNull(place, "place");
		Objects.requireNonNull(ticks, "ticks");
		if (ticks.isEmpty() || ticks.size() > MAX_TICKS) {
			throw new IllegalArgumentException("A phantom moment carries 1 to " + MAX_TICKS + " ticks: " + ticks.size());
		}
		List<byte[]> copied = new ArrayList<>(ticks.size());
		for (byte[] tick : ticks) {
			Objects.requireNonNull(tick, "tick");
			if (tick.length > MAX_TICK_BYTES) {
				throw new IllegalArgumentException("A tick of a phantom moment is over " + MAX_TICK_BYTES + " bytes: " + tick.length);
			}
			copied.add(tick.clone());
		}
		ticks = List.copyOf(copied);
		if (momentTick < 0 || momentTick >= ticks.size()) {
			throw new IllegalArgumentException("The moment's tick " + momentTick + " is outside its " + ticks.size() + " ticks");
		}
	}

	/** The bytes of one tick, a copy. */
	public byte[] tick(int index) {
		return ticks.get(index).clone();
	}
}
