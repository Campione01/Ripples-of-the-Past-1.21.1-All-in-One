package rotp.core.subsystems.time;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import rotp.core.api.time.TimeFields.Phase;
import rotp.core.api.time.TimeFields.Visual;
import rotp.core.network.s2c.TrTimeFieldsPacket;
import rotp.core.network.s2c.TrTimePhasesPacket;

/** Client thread. Snapshots belong to one level instance, even after a return to the same dimension. */
@ApiStatus.Internal
public final class TimeFieldMirror {
	private static final Map<Level, TimeFieldMirror> MIRRORS = new WeakHashMap<>();

	private final Map<Entity, Seen> phases = new WeakHashMap<>();
	private final List<Visual> pending = new ArrayList<>();
	private List<Visual> visible = List.of();
	private long session;
	private long generation;
	private long pendingSession;
	private long pendingGeneration;
	private int nextPage;

	private record Seen(WeakReference<Entity> spawn, Phase phase) {}

	public static void receive(Level level, TrTimeFieldsPacket packet) {
		if (level.isClientSide()) MIRRORS.computeIfAbsent(level, key -> new TimeFieldMirror()).apply(level, packet);
	}

	public static void receive(Level level, TrTimePhasesPacket packet) {
		TimeFieldMirror mirror = level.isClientSide() ? MIRRORS.get(level) : null;
		if (mirror != null) mirror.apply(level, packet);
	}

	public static List<Visual> visuals(Level level) {
		TimeFieldMirror mirror = level.isClientSide() ? MIRRORS.get(level) : null;
		return mirror == null ? List.of() : mirror.fields();
	}

	public static Phase phase(Entity entity) {
		TimeFieldMirror mirror = entity.level().isClientSide() ? MIRRORS.get(entity.level()) : null;
		return mirror == null ? Phase.NONE : mirror.phaseFor(entity);
	}

	public List<Visual> fields() {
		return visible;
	}

	public Phase phaseFor(Entity entity) {
		Seen seen = phases.get(entity);
		return seen != null && seen.spawn.get() == entity && !entity.isRemoved() ? seen.phase : Phase.NONE;
	}

	public void apply(Level level, TrTimeFieldsPacket packet) {
		if (!level.dimension().equals(packet.dimension()) || packet.session() < session
				|| packet.session() == session && packet.generation() <= generation) return;
		if (packet.page() == 0) {
			if (packet.session() < pendingSession
					|| packet.session() == pendingSession && packet.generation() <= pendingGeneration) return;
			pendingSession = packet.session();
			pendingGeneration = packet.generation();
			nextPage = 0;
			pending.clear();
		}
		if (packet.session() != pendingSession || packet.generation() != pendingGeneration || packet.page() != nextPage) return;
		nextPage++;
		pending.addAll(packet.fields());
		if (!packet.last()) return;
		if (session != pendingSession) phases.clear();
		session = pendingSession;
		generation = pendingGeneration;
		visible = List.copyOf(pending);
		pending.clear();
	}

	public void apply(Level level, TrTimePhasesPacket packet) {
		if (!level.dimension().equals(packet.dimension()) || packet.session() != session
				|| packet.generation() <= generation) return;
		generation = packet.generation();
		for (var entry : packet.entries()) {
			Entity entity = level.getEntity(entry.id());
			if (entity != null && entity.getUUID().equals(entry.spawn())) {
				phases.put(entity, new Seen(new WeakReference<>(entity), entry.phase()));
			}
		}
	}
}
