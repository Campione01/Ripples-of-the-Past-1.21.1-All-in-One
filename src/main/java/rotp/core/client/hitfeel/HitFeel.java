package rotp.core.client.hitfeel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.config.client.ClientModSettings;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.damagesource.DamageSource;

/**
 * Hit-stop and camera shake for the Stand hits the local player deals or takes: two client settings, off by default, as
 * neither 1.16 nor the official port had them. Only the picture reacts; the game's time, ticks and the server stay as
 * they are, and the local player's own body and camera are never held.
 * <p>
 * The signal is vanilla's damage event, which a landed hit sends to everyone tracking the target and to the target
 * itself. The core's Stand melee hit is the one of type jojo_ripples:stand_attack dealt directly by a Stand: the punch,
 * heavy punch, finisher and barrage paths and the damage helpers they share (EntityActionInstance.standEntityAttack). How
 * hard it was is read from the Stand's current action. No Minecraft client class is used here.
 */
public final class HitFeel {
	/** The longest hit-stop, at full strength. */
	public static final int MAX_HOLD_MILLIS = 90;
	/** A barrage stops the picture at most once in this time per Stand, so its stream of hits never stutters. */
	public static final int BARRAGE_GAP_MILLIS = 300;
	// shorter than a frame at 60 fps: nothing to see
	static final int MIN_HOLD_MILLIS = 8;

	/** How hard a hit lands: its hit-stop at full strength and the camera shake it asks for. */
	public enum Kind {
		LIGHT(50, 0.0F, 0),
		BARRAGE(40, 0.0F, 0),
		HEAVY(70, 0.6F, 6),
		FINISHER(90, 1.0F, 9);

		private final int holdMillis;
		private final float shake;
		private final int shakeTicks;

		Kind(int holdMillis, float shake, int shakeTicks) {
			this.holdMillis = holdMillis;
			this.shake = shake;
			this.shakeTicks = shakeTicks;
		}

		public int holdMillis() {
			return holdMillis;
		}

		public float shake() {
			return shake;
		}

		public int shakeTicks() {
			return shakeTicks;
		}
	}

	/** The player's settings. A strength of 0 does nothing, as the switch off does. */
	public record Options(boolean hitStop, float hitStopStrength, boolean cameraShake, float cameraShakeStrength) {
		public static final Options OFF = new Options(false, 0.0F, false, 0.0F);

		public static Options of(@Nullable ClientModSettings.Settings settings) {
			return settings == null ? OFF : new Options(settings.hitStop, settings.hitStopStrength, settings.cameraShake,
					settings.cameraShakeStrength);
		}

		public boolean any() {
			return hitStop && hitStopStrength > 0.0F || cameraShake && cameraShakeStrength > 0.0F;
		}
	}

	/** A Stand's hit: the Stand, its user (-1 when this client does not know it), the entity struck and how hard. */
	public record Hit(int standId, int standUserId, int victimId, Kind kind) {}

	/** Who sees it: the local player, the camera entity and the player's own summoned Stand (-1 for none). */
	public record Viewer(int playerId, int cameraId, int ownStandId) {}

	/** What a hit does here: the entities whose picture stops, for how long, and the camera shake it asks for. */
	public record Reaction(int holdMillis, List<Integer> held, float shake, int shakeTicks) {
		public static final Reaction NONE = new Reaction(0, List.of(), 0.0F, 0);
	}

	private final Map<Integer, Long> lastBarrageStop = new HashMap<>();

	/** Only a hit the viewer dealt with its Stand or took (on itself or on its Stand) reacts. */
	public Reaction react(Options options, Hit hit, Viewer viewer, long nowMillis) {
		boolean dealt = hit.standUserId() >= 0 && hit.standUserId() == viewer.playerId();
		boolean taken = hit.victimId() == viewer.playerId() || viewer.ownStandId() >= 0 && hit.victimId() == viewer.ownStandId();
		if (!options.any() || !dealt && !taken) {
			return Reaction.NONE;
		}
		int hold = options.hitStop() ? holdMillis(hit.kind(), options.hitStopStrength()) : 0;
		if (hold > 0 && hit.kind() == Kind.BARRAGE) {
			Long last = lastBarrageStop.get(hit.standId());
			if (last != null && nowMillis - last < BARRAGE_GAP_MILLIS) {
				hold = 0;
			}
			else {
				rememberBarrageStop(hit.standId(), nowMillis);
			}
		}
		List<Integer> held = new ArrayList<>(2);
		if (hold > 0) {
			for (int id : new int[] { hit.standId(), hit.victimId() }) {
				if (id != viewer.playerId() && id != viewer.cameraId() && !held.contains(id)) {
					held.add(id);
				}
			}
		}
		float shake = options.cameraShake() && options.cameraShakeStrength() > 0.0F ? hit.kind().shake() : 0.0F;
		if (held.isEmpty() && shake <= 0.0F) {
			return Reaction.NONE;
		}
		return new Reaction(held.isEmpty() ? 0 : hold, List.copyOf(held), shake, shake > 0.0F ? hit.kind().shakeTicks() : 0);
	}

	/** The hit-stop of a hit at this strength (0 to 1): 0 when it would last less than a frame. */
	public static int holdMillis(Kind kind, float strength) {
		float unit = Float.isFinite(strength) ? Math.max(0.0F, Math.min(1.0F, strength)) : 0.0F;
		int millis = Math.round(Math.min(kind.holdMillis(), MAX_HOLD_MILLIS) * unit);
		return millis < MIN_HOLD_MILLIS ? 0 : millis;
	}

	private void rememberBarrageStop(int standId, long nowMillis) {
		if (lastBarrageStop.size() >= 64) {
			lastBarrageStop.values().removeIf(last -> nowMillis - last >= BARRAGE_GAP_MILLIS);
		}
		lastBarrageStop.put(standId, nowMillis);
	}

	public void clear() {
		lastBarrageStop.clear();
	}

	/** The Stand that dealt this as a core Stand melee hit, or null for any other damage. */
	@Nullable
	public static StandEntity attacker(DamageSource source) {
		return source.getDirectEntity() instanceof StandEntity stand && source.is(ModDamageTypes.STAND_ATTACK) ? stand : null;
	}

	/** How hard the Stand's hit was, by the action it runs now. */
	public static Kind kind(StandEntity stand) {
		EntityActionInstance action = LivingComponentAction.getCurEntityAction(stand);
		return action != null ? kind(action.ability) : Kind.LIGHT;
	}

	public static Kind kind(EntityActionType ability) {
		boolean finisher = ability instanceof Ability standAbility && standAbility.isStandFinisherOf != null;
		if (ability instanceof StandEntityBarrageAbility) {
			return Kind.BARRAGE;
		}
		if (StandEntityPunchAbility.isHeavyAttack(ability)) {
			return finisher ? Kind.FINISHER : Kind.HEAVY;
		}
		return finisher ? Kind.FINISHER : Kind.LIGHT;
	}
}
