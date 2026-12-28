package rotp.core.subsystems.target;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.core.api.perception.PerceptionBlockers;

/**
 * Aim target that is constantly synchronized from player client to server
 */
public class ActionTargetAim {
	protected ActionTarget target = ActionTarget.EMPTY;
	protected ActionTarget targetPrev = ActionTarget.EMPTY;
	protected boolean clientEntityMissing;
	@Nullable private ActionTarget missingId;

	public void setTarget(ActionTarget target) {
		setTarget(target, false);
	}

	public void setTarget(ActionTarget target, boolean clientEntityMissing) {
		this.target = target;
		this.clientEntityMissing = clientEntityMissing;
		this.missingId = null;
	}

	/**
	 * Server: stores an aim the client sent. An entity the server cannot find is stored as no aim, and remembered as
	 * such until the next aim: 1.16 PowerBaseImpl.checkTarget emptied the whole target of a press on it, whatever an
	 * action would have put in its place.
	 */
	public void setTargetFromClient(ActionTarget received, Level level) {
		restore(fromClient(received, level));
	}

	/** A press may be rolled back or handed to a newly summoned Stand. Keep the original miss separate. */
	public record Snapshot(ActionTarget target, boolean missing, @Nullable ActionTarget missingId) {}

	public static Snapshot fromClient(ActionTarget received, Level level) {
		ActionTarget resolved = received.resolveEntityId(level);
		boolean missing = received.getType() == ActionTarget.TargetType.ENTITY
				&& resolved.getType() == ActionTarget.TargetType.EMPTY;
		return new Snapshot(resolved, missing, missing ? received.copy() : null);
	}

	public Snapshot snapshot() {
		return new Snapshot(target.copy(), clientEntityMissing, missingId);
	}

	public void restore(Snapshot aim) {
		setTarget(aim.target(), aim.missing());
		missingId = aim.missingId();
	}

	/** Only a Stand attack may reinterpret a missing client id as a part. Other actions still see the original miss. */
	public ActionTarget standAttackTarget(LivingEntity observer) {
		if (missingId != null) {
			ActionTarget contact = missingId.forStandAttack().resolveEntityId(observer.level());
			if (contact.getEntity() != contact.getMainEntity()
					&& !PerceptionBlockers.isBlocked(observer, contact.getMainEntity())) {
				return contact;
			}
		}
		return target.forStandAttack().resolveEntityId(observer.level());
	}

	/** Whether the stored aim is an entity the client aimed at and the server cannot find. */
	public boolean isClientEntityMissing() {
		return clientEntityMissing;
	}

	public boolean checkDirty() {
		boolean dirty = !target.equals(targetPrev);
		this.targetPrev = target;
		return dirty;
	}

	public ActionTarget getTarget() {
		return target;
	}

}
