package rotp.core.api.stand;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;

/**
 * Any body with a part of the Saint's Corpse can lose one in place of its life. The add-on decides whether one can fall
 * now. Protection against Stand theft, nullification, overwriting and return to zero requires a Stand user with every part.
 *
 * <p>Asked on the server thread; on a client the answer is always no.</p>
 */
public final class SaintCorpseHolders {
	/** The side of the add-on the corpse belongs to. Called on the server thread. */
	public interface Corpse {
		/** Whether this body has every part at this moment, carried or taken in. Changes nothing. */
		boolean isWholeWith(LivingEntity body);

		/**
		 * Lets one part, chosen by chance, fall out of a body that would die now, which it then does not. Asked for every
		 * player and creature that dies, whatever they have.
		 *
		 * @return true once the part lies in the world; false when the body has to die: it has none, none can fall, one fell
		 *         too short a time ago, or its Stand is one the corpse saves nobody of
		 */
		boolean dropOnePart(LivingEntity body);
	}

	private record Owned(ResourceLocation owner, Corpse corpse) {}

	@Nullable private static volatile Owned owned;
	private static volatile boolean failureLogged;

	private SaintCorpseHolders() {}

	/**
	 * For the add-on the corpse belongs to, once, while the mods are being set up.
	 *
	 * @throws IllegalStateException when somebody has registered already: there is only one corpse
	 */
	public static synchronized void register(ResourceLocation owner, Corpse corpse) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(corpse, "corpse");
		if (owned != null) {
			throw new IllegalStateException("The Saint's Corpse is " + owned.owner() + "'s already: " + owner);
		}
		owned = new Owned(owner, corpse);
	}

	/** Whether the entity is a Stand user, or the Stand of one, who has every part. No for null. */
	public static boolean isStandUserWithAll(@Nullable Entity entity) {
		return owned != null && entity instanceof LivingEntity living && !living.level().isClientSide()
				&& hasAll(StandUtil.getStandUser(living));
	}

	/**
	 * The same for a state that keeps only the id of its owner, looked for in every level. No for null and for one who is
	 * not loaded.
	 */
	public static boolean isStandUserWithAll(MinecraftServer server, @Nullable UUID userId) {
		if (owned == null || userId == null) {
			return false;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(userId);
			if (entity != null) {
				return isStandUserWithAll(entity);
			}
		}
		return false;
	}

	/**
	 * Whether the corpse keeps a Stand from the one who would take or replace it: its user has every part, and it is somebody
	 * else's hand. The user's own hand, also through their Stand, and that of the owner of the creature that carries the Stand
	 * go through as ever.
	 *
	 * @param target the user of the Stand
	 * @param taker  who does it; null when nobody does (a command, a world rule), which nothing is kept from. For a change
	 *               announced by the core see {@link StandPowerTransitions#takerOf}
	 */
	public static boolean keepsStandFrom(@Nullable LivingEntity target, @Nullable Entity taker) {
		return target != null && taker != null && StandNullificationEvent.standUserOf(taker) != target
				&& !(target instanceof OwnableEntity owned && taker.getUUID().equals(owned.getOwnerUUID()))
				&& isStandUserWithAll(target);
	}

	/**
	 * For an attack that borrows the damage type of the void or of the kill command, from which the corpse saves nobody.
	 * The damage stays what it is for everybody and everything else: its type, its message, nobody's kill. Only the corpse
	 * takes it for the blow it is, which costs one part.
	 *
	 * @param borrowed the damage as the attack would deal it, without a place of its own
	 */
	public static DamageSource asAttack(DamageSource borrowed) {
		return new Attack(borrowed);
	}

	/** Whether the damage comes from {@link #asAttack}. */
	@ApiStatus.Internal
	public static boolean isAttack(DamageSource source) {
		return source instanceof Attack;
	}

	private static final class Attack extends DamageSource {
		Attack(DamageSource borrowed) {
			super(borrowed.typeHolder(), borrowed.getDirectEntity(), borrowed.getEntity());
		}
	}

	/** Whether the core needs to remember health before a blow. No inventory or custody lookup. */
	@ApiStatus.Internal
	public static boolean isRegistered() {
		return owned != null;
	}

	/**
	 * Lets one part fall from a dying player or creature, with or without a Stand, however many they have.
	 *
	 * @return true once the part lies in the world; false when they have to die ({@link Corpse})
	 */
	@ApiStatus.Internal
	public static boolean dropOnePart(LivingEntity dying) {
		Owned current = owned;
		if (current == null || dying.level().isClientSide()) {
			return false;
		}
		try {
			return current.corpse().dropOnePart(dying);
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error("{} could not let a part of the Saint's Corpse fall from {}", current.owner(),
					dying, error);
			return false;
		}
	}

	private static boolean hasAll(LivingEntity user) {
		Owned current = owned;
		return current != null && StandSlots.holdsAnyStand(user) && isWhole(current, user);
	}

	private static boolean isWhole(Owned current, LivingEntity user) {
		try {
			return current.corpse().isWholeWith(user);
		}
		catch (RuntimeException error) {
			// asked for many bodies in one tick
			if (!failureLogged) {
				failureLogged = true;
				JojoMod.getLogger().error("{} could not tell whether {} has the whole Saint's Corpse; it counts as no, and"
						+ " this is logged once", current.owner(), user, error);
			}
			return false;
		}
	}
}
