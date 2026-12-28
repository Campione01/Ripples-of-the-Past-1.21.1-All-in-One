package rotp.addons.mandom.mixin;

import java.util.UUID;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemEntity.class)
public interface ItemDropAccess {
    @Accessor("pickupDelay")
    int rotpMandom$pickupDelay();

    @Accessor("health")
    int rotpMandom$health();

    @Accessor("thrower")
    UUID rotpMandom$thrower();
}
