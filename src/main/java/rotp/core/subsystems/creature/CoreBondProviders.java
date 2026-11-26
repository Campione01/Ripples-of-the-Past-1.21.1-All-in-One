package rotp.core.subsystems.creature;

import java.util.UUID;
import java.util.function.BiConsumer;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.BondProvider;
import rotp.core.api.creature.LifeformTier;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;

/** The core's bond providers, asked first and in this order. */
@ApiStatus.Internal
public final class CoreBondProviders {
	/** A lifeform Gold Experience made, while it still counts toward its creator's limit (the owner: then permanent). */
	public static final ResourceLocation GOLD_EXPERIENCE = JojoMod.resLoc("gold_experience");
	/** A tamed animal, a horse with an owner. */
	public static final ResourceLocation OWNED = JojoMod.resLoc("owned");
	/** A vampire's Hungry Zombie. */
	public static final ResourceLocation HUNGRY_ZOMBIE = JojoMod.resLoc("hungry_zombie");

	private CoreBondProviders() {}

	/** How long the bond has held, in ticks, when its kind tells (a Gold Experience lifeform's age); -1 otherwise. */
	public static long ageOf(Bond bond, long now) {
		if (GOLD_EXPERIENCE.equals(bond.source()) && bond.until() != Bond.OPEN) {
			return Math.max(0L, now - (bond.until() - GECreatedLifeformEffect.COUNTED_TICKS));
		}
		return -1L;
	}

	public static void registerAll(BiConsumer<ResourceLocation, BondProvider> register) {
		register.accept(GOLD_EXPERIENCE, CoreBondProviders::goldExperienceBond);
		register.accept(OWNED, CoreBondProviders::ownedBond);
		register.accept(HUNGRY_ZOMBIE, CoreBondProviders::hungryZombieBond);
	}

	private static Bond goldExperienceBond(Mob creature) {
		long now = creature.level().getGameTime();
		for (StandEffectInstance effect : (Iterable<StandEffectInstance>) StandEffectsTarget.getEffectsReadOnly(creature)::iterator) {
			if (effect instanceof GECreatedLifeformEffect lifeform && !lifeform.isStopped()
					&& lifeform.countsTowardLimit(now)) {
				LivingEntity user = lifeform.getStandUser();
				if (user != null) {
					long created = lifeform.getCreatedGameTime();
					long until = lifeform.isGeneCopy() ? lifeform.copyEndsAt()
							: created < 0L ? Bond.OPEN : created + GECreatedLifeformEffect.COUNTED_TICKS;
					return new Bond(user.getUUID(), GOLD_EXPERIENCE, until,
							LifeformTier.of(lifeform.getUserPower()).defenceRadius());
				}
			}
		}
		return null;
	}

	private static Bond ownedBond(Mob creature) {
		if (creature instanceof OwnableEntity ownable) {
			UUID owner = ownable.getOwnerUUID();
			if (owner != null) {
				return new Bond(owner, OWNED);
			}
		}
		return null;
	}

	private static Bond hungryZombieBond(Mob creature) {
		if (creature instanceof HungryZombieEntity zombie) {
			UUID owner = zombie.getOwnerUUID();
			if (owner != null) {
				return new Bond(owner, HUNGRY_ZOMBIE);
			}
		}
		return null;
	}
}
