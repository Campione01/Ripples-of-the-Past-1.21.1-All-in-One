package rotp.addons.sbrextras.client.mount;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.mount.MountMenu;
import rotp.addons.sbrextras.mount.MountSlot;

/** Names an empty wardrobe slot under the pointer; a hidden one says how to bring it back. */
@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class WardrobeHints {
    private WardrobeHints() {}

    @SubscribeEvent
    public static void render(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen) || !screen.getMenu().getCarried().isEmpty()) {
            return;
        }
        MountMenu wardrobe = MountMenu.of(screen.getMenu());
        if (wardrobe == null || !wardrobe.appearance()) {
            return;
        }
        int mouseX = event.getMouseX() - screen.getGuiLeft();
        int mouseY = event.getMouseY() - screen.getGuiTop();
        for (MountSlot part : MountSlot.ORDER) {
            var slot = wardrobe.slot(part);
            if (mouseX < slot.x - 1 || mouseX >= slot.x + 17 || mouseY < slot.y - 1 || mouseY >= slot.y + 17 || slot.hasItem()) {
                continue;
            }
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.rotp_sbr_extras.mount." + part.name().toLowerCase(Locale.ROOT)));
            if (!slot.isActive()) {
                lines.add(Component.translatable("gui.rotp_sbr_extras.mount.old_item").withStyle(ChatFormatting.GRAY));
            }
            event.getGuiGraphics().renderComponentTooltip(Minecraft.getInstance().font, lines, event.getMouseX(), event.getMouseY());
            return;
        }
    }
}
