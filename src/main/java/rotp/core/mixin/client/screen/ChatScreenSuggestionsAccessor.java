package rotp.core.mixin.client.screen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.screens.ChatScreen;

@Mixin(ChatScreen.class)
public interface ChatScreenSuggestionsAccessor {
	@Accessor("commandSuggestions")
	CommandSuggestions jojo_ripples$commandSuggestions();
}
