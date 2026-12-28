package rotp.addons.twoh.client.overwrite.looks.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LookUse {
    /** Whether it uses the item in one of its hands, and in which, in one byte. A client takes the item up with it. */
    @Accessor("DATA_LIVING_ENTITY_FLAGS")
    static EntityDataAccessor<Byte> twoh$flags() {
        throw new AssertionError();
    }

    /** Without telling the holder's data, which stays that of what he really uses. */
    @Accessor("useItem")
    void twoh$use(ItemStack stack);

    @Accessor("useItemRemaining")
    void twoh$useFor(int ticks);
}
