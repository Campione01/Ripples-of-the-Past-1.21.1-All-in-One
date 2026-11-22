package rotp.core.subsystems.fate;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * What one attack is, for a fate that awaits one attack: everything a fate's dodge or carried result counts as the same
 * attack has the same key. In order: an attack an add-on declared ({@code FateLedger.attackInstance}, the two parts of a
 * Bites the Dust blast), a blast while it hurts and pushes, a thrown potion while it breaks, a shot or a cast by its
 * UUID (a lingering cloud by the potion that left it), and otherwise the one damage transaction itself.
 */
public final class AttackInstances {
	private static final ThreadLocal<Deque<Object>> OPEN = ThreadLocal.withInitial(ArrayDeque::new);
	/** The cloud a breaking potion left, to the potion: its effects are that shot's. */
	private static final Map<UUID, UUID> CLOUD_OF = new HashMap<>();

	private AttackInstances() {}

	/** An attack begins on this thread: a declared one, a blast, a breaking potion. */
	public static void enter(Object attack) {
		OPEN.get().push(attack);
	}

	public static void exit(Object attack) {
		Deque<Object> open = OPEN.get();
		// what a thrown exception left open is closed with what holds it
		while (!open.isEmpty()) {
			if (open.pop() == attack) {
				return;
			}
		}
	}

	@Nullable
	static Object current() {
		Object open = OPEN.get().peek();
		return open instanceof Entity shot ? shot.getUUID() : open;
	}

	/** A cloud joined the level while a potion broke: its effects belong to that potion. */
	static void joined(Entity entity) {
		Object open = OPEN.get().peek();
		if (open instanceof Entity shot && entity != shot && entity instanceof TraceableEntity) {
			CLOUD_OF.put(entity.getUUID(), shot.getUUID());
		}
	}

	static void left(Entity entity) {
		CLOUD_OF.remove(entity.getUUID());
	}

	static void clear() {
		CLOUD_OF.clear();
		OPEN.remove();
	}

	/** The key of an attack that hurts: the transaction stands for a blow that is nothing else. */
	static Object keyOf(DamageSource source, Object transaction) {
		Object open = current();
		if (open != null) {
			return open;
		}
		Object shot = shotKey(source.getDirectEntity(), source.getEntity());
		return shot != null ? shot : transaction;
	}

	/** The key of an attack that gives an effect: the transaction stands for an effect that is nothing else. */
	static Object keyOfEffect(@Nullable Entity source, Object transaction) {
		Object open = current();
		if (open != null) {
			return open;
		}
		Object shot = shotKey(source, null);
		return shot != null ? shot : transaction;
	}

	/** A shot or a cast that carries the attack, by its UUID; null for a blow, a Stand's or a creature's own. */
	@Nullable
	static UUID shotKey(@Nullable Entity direct, @Nullable Entity attacker) {
		if (direct == null || direct == attacker || direct instanceof LivingEntity || direct instanceof StandEntity
				|| direct instanceof PrimedTnt || !(direct instanceof Projectile || direct instanceof TraceableEntity)) {
			return null;
		}
		UUID potion = CLOUD_OF.get(direct.getUUID());
		return potion != null ? potion : direct.getUUID();
	}
}
