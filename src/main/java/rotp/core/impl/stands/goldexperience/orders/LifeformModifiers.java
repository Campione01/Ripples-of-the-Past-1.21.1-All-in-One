package rotp.core.impl.stands.goldexperience.orders;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import net.minecraft.nbt.CompoundTag;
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
    public static final class TimedReturn extends ReturnOrder {
        public TimedReturn() {
            super(Trigger.TIMER);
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
        private static final String GRANT = "FrenzyGrant";

        @Override
        public void start(OrderContext order, boolean resumed) {
            CompoundTag data = order.data();
            if (!resumed) {
                data.putUUID(GRANT, UUID.randomUUID());
            }
            if (!data.hasUUID(GRANT)) {
                // Legacy saves cannot identify which part of a shared effect came from Frenzy.
                return;
            }
            UUID grant = data.getUUID(GRANT);
            Mob creature = order.creature();
            int ticks = Math.max(order.ticksLeft(), 1);
            StandStatusOrigins.apply(creature,
                    new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks, LifeformTier.ofLifeform(creature).effectBoost()),
                    null, grant);
            StandStatusOrigins.apply(creature, new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 0), null, grant);
        }

        @Override
        public void stop(OrderContext order, OrderEndReason reason) {
            if (order.data().hasUUID(GRANT)) {
                StandStatusOrigins.clearGrant(order.creature(), order.data().getUUID(GRANT));
            }
        }
    }
}
