package rotp.addons.d4c.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.item.ItemEntity;

@Mixin(ItemEntity.class)
public interface ItemEntityAgeAccess {
    @Accessor("age")
    void d4c$setAge(int age);
}
