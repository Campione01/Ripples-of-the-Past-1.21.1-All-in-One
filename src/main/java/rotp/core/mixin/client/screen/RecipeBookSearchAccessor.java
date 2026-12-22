package rotp.core.mixin.client.screen;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;

@Mixin(RecipeBookComponent.class)
public interface RecipeBookSearchAccessor {
	@Nullable
	@Accessor("searchBox")
	EditBox jojo_ripples$searchBox();
}
