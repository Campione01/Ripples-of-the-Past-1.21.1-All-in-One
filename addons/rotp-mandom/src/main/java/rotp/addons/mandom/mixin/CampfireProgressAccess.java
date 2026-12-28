package rotp.addons.mandom.mixin;

import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CampfireBlockEntity.class)
public interface CampfireProgressAccess {
    @Accessor("cookingProgress")
    int[] rotpMandom$cookingProgress();

    @Accessor("cookingTime")
    int[] rotpMandom$cookingTime();
}
