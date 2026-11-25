package rotp.core.impl.stands.goldexperience.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 騎乘: a horse and its kin (a camel too) is tame and saddled for the order's time, so that its owner can mount and
 * steer it; when the order ends it is as it was, the saddle it was lent gone with it (it never drops: GoldExperienceOrderEvents).
 * A pig or a strider is steered with its own item and is not lent a saddle.
 */
public final class RideOrder implements OrderBehaviour {
    /** The horse inventory's saddle slot (AbstractHorse#getSlot). */
    static final int SADDLE_SLOT = 400;
    static final String WAS_TAME = "WasTame";
    static final String LENT_SADDLE = "LentSaddle";

    @Override
    public void start(OrderContext order, boolean resumed) {
        if (resumed || !(order.creature() instanceof AbstractHorse horse)) {
            return;
        }
        order.data().putBoolean(WAS_TAME, horse.isTamed());
        horse.setTamed(true);
        if (!horse.isSaddled()) {
            SlotAccess saddle = horse.getSlot(SADDLE_SLOT);
            if (saddle.set(new ItemStack(Items.SADDLE))) {
                order.data().putBoolean(LENT_SADDLE, true);
            }
        }
    }

    @Override
    public void stop(OrderContext order, OrderEndReason reason) {
        if (order.creature() instanceof AbstractHorse horse) {
            takeBackSaddle(horse, order);
            if (!order.data().getBoolean(WAS_TAME)) {
                horse.setTamed(false);
            }
        }
        order.creature().ejectPassengers();
    }

    static void takeBackSaddle(AbstractHorse horse, OrderContext order) {
        if (order.data().getBoolean(LENT_SADDLE)) {
            horse.getSlot(SADDLE_SLOT).set(ItemStack.EMPTY);
            order.data().remove(LENT_SADDLE);
        }
    }

    @Override
    @Nullable
    public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
        if (creature.isBaby() || creature instanceof Llama) {
            return CreatureOrders.REFUSED_NOT_FOR_KIND;
        }
        return null;
    }
}
