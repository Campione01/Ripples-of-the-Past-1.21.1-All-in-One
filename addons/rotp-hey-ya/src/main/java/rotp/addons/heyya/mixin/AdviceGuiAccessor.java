package rotp.addons.heyya.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Gui.class)
public interface AdviceGuiAccessor {
    @Accessor("overlayMessageString")
    Component heyya$overlay();

    @Accessor("overlayMessageTime")
    void heyya$setRemaining(int ticks);
}
