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
 * Prepares a horse or camel for riding by temporarily taming it and lending it a saddle. The order only
 * takes back what it granted. Vanilla handles mounting, steering, and dismounting.
 */
public final class RideOrder implements OrderBehaviour {
    /** The horse inventory's saddle slot (AbstractHorse#getSlot). */
    static final int SADDLE_SLOT = 400;
    static final String WAS_TAME = "WasTame";
    static final String LENT_SADDLE = "LentSaddle";

    @Override
    public void start(OrderContext order, boolean resumed) {
        if (resumed || !(order.creature() instanceof AbstractHorse horse) || !canPrepare(horse)) {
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
        if (order.creature() instanceof AbstractHorse horse && order.data().contains(WAS_TAME)) {
            takeBackSaddle(horse, order);
            if (!order.data().getBoolean(WAS_TAME)) {
                horse.setTamed(false);
            }
        }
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
        return creature instanceof AbstractHorse horse && canPrepare(horse)
                ? null : CreatureOrders.REFUSED_NOT_FOR_KIND;
    }

    private static boolean canPrepare(AbstractHorse horse) {
        if (horse.isBaby() || horse instanceof Llama) {
            return false;
        }
        return horse.isSaddled() ? !horse.isTamed() : horse.getSlot(SADDLE_SLOT) != SlotAccess.NULL;
    }
}
