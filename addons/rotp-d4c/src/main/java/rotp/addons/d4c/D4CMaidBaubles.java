package rotp.addons.d4c;

import java.util.List;
import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** Isolate optional TLM types. The old accessory handler is only a migration source. */
final class D4CMaidBaubles {
    static final String MOD_ID = "touhou_little_maid";
    private static final boolean LOADED = ModList.get().isLoaded(MOD_ID);

    private D4CMaidBaubles() {}

    static boolean isMaid(LivingEntity entity) {
        return LOADED && Access.isMaid(entity);
    }

    static @Nullable IItemHandlerModifiable legacySlots(LivingEntity entity) {
        return isMaid(entity) ? Access.baubles(entity) : null;
    }

    static List<IItemHandlerModifiable> storage(LivingEntity entity) {
        return isMaid(entity) ? Access.inventories(entity) : List.of();
    }

    private static final class Access {
        private static boolean isMaid(LivingEntity entity) {
            return entity instanceof EntityMaid;
        }

        private static IItemHandlerModifiable baubles(LivingEntity entity) {
            return ((EntityMaid) entity).getMaidBauble();
        }

        private static List<IItemHandlerModifiable> inventories(LivingEntity entity) {
            EntityMaid maid = (EntityMaid) entity;
            return List.of(maid.getMaidInv(), maid.getHideInv(), maid.getTaskInv());
        }

    }
}
