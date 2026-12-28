package rotp.addons.sbrextras.mixin.cigarettes;

import net.minecraft.world.item.crafting.RecipeCache;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CrafterBlock.class)
public interface CrafterCacheAccess {
    @Accessor("RECIPE_CACHE")
    static RecipeCache extras$recipes() {
        throw new AssertionError();
    }
}
