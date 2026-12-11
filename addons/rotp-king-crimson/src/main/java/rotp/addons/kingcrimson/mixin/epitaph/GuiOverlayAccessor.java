package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;

/** The action bar's message: a clip of Epitaph takes its own hint off when it ends, and leaves anybody else's. */
@Mixin(Gui.class)
public interface GuiOverlayAccessor {
    @Accessor("overlayMessageString")
    Component kingCrimson$overlayMessage();

    @Accessor("overlayMessageTime")
    void kingCrimson$setOverlayMessageTime(int ticks);
}
