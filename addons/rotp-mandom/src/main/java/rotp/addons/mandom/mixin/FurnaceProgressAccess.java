package rotp.addons.mandom.mixin;

import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractFurnaceBlockEntity.class)
public interface FurnaceProgressAccess {
    @Accessor("litTime")
    int rotpMandom$litTime();

    @Accessor("cookingProgress")
    int rotpMandom$cookingProgress();

    @Accessor("cookingTotalTime")
    int rotpMandom$cookingTotalTime();
}
