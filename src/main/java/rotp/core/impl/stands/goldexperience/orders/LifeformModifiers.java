package rotp.core.impl.stands.goldexperience.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.standpower.effect.UserStandEffects;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Mob;

/** Gold Experience's orders that change the creature itself rather than where it goes or what it fights. */
public final class LifeformModifiers {
    private LifeformModifiers() {}

    /**
     * 延時誕生 ("makes it later"): the object stays an object this many ticks before it turns (a trap). Read when the
     * lifeform is made (GoldExperienceBirthOrders); never begun on a creature.
     */
    public static final class DelayedBirth implements OrderBehaviour {
        @Override
        public void start(OrderContext order, boolean resumed) {}
    }

    /**
     * 定時還原 (the banana that turns back into Polpo's gun): when its time is up the lifeform turns back into its source,
     * and its place among its creator's lifeforms is freed. Cancelled, it does nothing.
     */
    public static final class TimedReturn implements OrderBehaviour {
        @Override
        public void start(OrderContext order, boolean resumed) {}

        @Override
        public void stop(OrderContext order, OrderEndReason reason) {
            if (reason == OrderEndReason.EXPIRED) {
                UserStandEffects.getEffectsTargetedBy(order.creature(), ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                        .filter(record -> !record.isStopped())
                        .forEach(GECreatedLifeformEffect::remove);
            }
        }
    }

    /** 毒性 (the poisonous snake): its hits poison (GoldExperienceOrderEvents). */
    public static final class Venom implements OrderBehaviour {
        public static final int POISON_TICKS = 80;

        @Override
        public void start(OrderContext order, boolean resumed) {}
    }

    /** 成長 ("grows at his will"): a young one becomes adult at once. */
    public static final class Grow implements OrderBehaviour {
        @Override
        public void start(OrderContext order, boolean resumed) {
            if (order.creature() instanceof AgeableMob ageable && ageable.isBaby()) {
                ageable.setAge(0);
            }
        }

        @Override
        @Nullable
        public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
            return creature instanceof AgeableMob ageable && ageable.isBaby() ? null : CreatureOrders.REFUSED_NOT_FOR_KIND;
        }
    }

    /** 狂暴: Strength I (stronger by its creator's tier) and Speed I for the order's time. */
    public static final class Frenzy implements OrderBehaviour {
        @Override
        public void start(OrderContext order, boolean resumed) {
            Mob creature = order.creature();
            int ticks = Math.max(order.ticksLeft(), 1);
            creature.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks, LifeformTier.ofLifeform(creature).effectBoost()));
            creature.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 0));
        }

        @Override
        public void stop(OrderContext order, OrderEndReason reason) {
            Mob creature = order.creature();
            creature.removeEffect(MobEffects.DAMAGE_BOOST);
            creature.removeEffect(MobEffects.MOVEMENT_SPEED);
        }
    }
}
