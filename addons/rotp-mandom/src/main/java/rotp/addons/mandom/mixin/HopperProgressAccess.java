package rotp.addons.mandom.mixin;

import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(HopperBlockEntity.class)
public interface HopperProgressAccess {
    @Accessor("cooldownTime")
    int rotpMandom$cooldownTime();
}
