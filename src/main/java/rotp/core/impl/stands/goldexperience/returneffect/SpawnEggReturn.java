package rotp.core.impl.stands.goldexperience.returneffect;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.gameevent.GameEvent;

final class SpawnEggReturn {
    private SpawnEggReturn() {}

    @Nullable
    static ItemStack hatch(ReturnContext context, ItemStack stack) {
        EntityType<?> type;
        if (stack.getItem() instanceof SpawnEggItem egg) {
            type = egg.getType(stack);
        } else {
            var data = stack.get(DataComponents.ENTITY_DATA);
            type = data != null ? EntityType.by(data.copyTag()).orElse(null) : null;
        }
        if (type == null || !context.canInteract(context.pos(), stack)) {
            return null;
        }
        return spawn(context, stack, type) ? ItemStack.EMPTY : null;
    }

    private static <T extends Entity> boolean spawn(ReturnContext context, ItemStack stack, EntityType<T> type) {
        T mob = type.create(context.level(),
                EntityType.createDefaultStackConfig(context.level(), stack, context.creator()),
                context.pos(), MobSpawnType.SPAWN_EGG, true, false);
        if (mob == null || !context.level().tryAddFreshEntityWithPassengers(mob) || mob.isRemoved()) {
            return false;
        }
        context.level().gameEvent(context.creator(), GameEvent.ENTITY_PLACE, mob.position());
        return true;
    }
}
