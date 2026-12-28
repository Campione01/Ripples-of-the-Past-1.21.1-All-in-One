package rotp.addons.sbrextras.client.mount;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.mount.MountFeature;
import rotp.addons.sbrextras.mount.PigMenu;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PigScreen extends AbstractContainerScreen<PigMenu> {
    public PigScreen(PigMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(MountFeature.PIG_MENU.get(), PigScreen::new);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(MountScreens.BACKGROUND, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        MountScreens.frames(graphics, menu.extras$wardrobe(), leftPos, topPos);
        InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, leftPos + 26, topPos + 18,
                leftPos + 78, topPos + 70, 24, 0.25F, mouseX, mouseY, menu.pig());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
