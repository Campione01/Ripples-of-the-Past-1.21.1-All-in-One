package rotp.addons.sbrextras.mixin.cigarettes;

import java.lang.ref.WeakReference;

import net.minecraft.world.item.crafting.RecipeCache;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RecipeCache.class)
public interface RecipeCacheAccess {
    @Accessor("cachedRecipeManager")
    WeakReference<RecipeManager> extras$manager();
}
