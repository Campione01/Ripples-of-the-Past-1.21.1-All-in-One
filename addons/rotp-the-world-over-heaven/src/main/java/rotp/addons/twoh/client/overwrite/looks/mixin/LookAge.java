package rotp.addons.twoh.client.overwrite.looks.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How far an item on the ground has turned. */
@Mixin(ItemEntity.class)
public interface LookAge {
    @Accessor("age")
    void twoh$age(int ticks);
}
