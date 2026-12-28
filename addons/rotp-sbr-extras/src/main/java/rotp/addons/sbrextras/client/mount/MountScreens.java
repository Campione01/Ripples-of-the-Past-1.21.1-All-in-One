package rotp.addons.sbrextras.client.mount;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.mount.MountMenu;
import rotp.addons.sbrextras.mount.MountSlot;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class MountScreens {
    static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("textures/gui/container/horse.png");
    private static final ResourceLocation SLOTS = ResourceLocation.withDefaultNamespace("container/horse/chest_slots");

    private MountScreens() {}

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof HorseInventoryScreen screen) {
            MountMenu wardrobe = MountMenu.of(screen.getMenu());
            if (wardrobe != null) {
                event.addListener(new PageButton(screen, wardrobe));
            }
        }
    }

    // The tab sits outside the inventory. Letting the container handle its release drops the cursor stack.
    @SubscribeEvent
    public static void release(ScreenEvent.MouseButtonReleased.Pre event) {
        if (event.getButton() == 0 && event.getScreen() instanceof HorseInventoryScreen screen
                && screen.isDragging() && screen.getFocused() instanceof PageButton) {
            screen.setDragging(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void background(ContainerScreenEvent.Render.Background event) {
        if (event.getContainerScreen() instanceof HorseInventoryScreen screen) {
            MountMenu wardrobe = MountMenu.of(screen.getMenu());
            if (wardrobe == null) {
                return;
            }
            for (var child : screen.children()) {
                if (child instanceof PageButton button) {
                    button.visible = wardrobe.appearance() || wardrobe.hasVisibleSlot();
                }
            }
            if (wardrobe.appearance()) {
                int x = screen.getGuiLeft();
                int y = screen.getGuiTop();
                // Cover the vanilla chest grid with its own empty panel. The preview stays in place.
                event.getGuiGraphics().blit(BACKGROUND, x + 79, y + 17, 79, 17, 90, 54);
                frames(event.getGuiGraphics(), wardrobe, x, y);
            }
        }
    }

    static void frames(GuiGraphics graphics, MountMenu wardrobe, int x, int y) {
        for (MountSlot part : MountSlot.ORDER) {
            var slot = wardrobe.slot(part);
            if (slot.isActive()) {
                graphics.blitSprite(SLOTS, 90, 54, 0, 0, x + slot.x - 1, y + slot.y - 1, 18, 18);
            }
        }
    }

    private static final class PageButton extends Button {
        PageButton(HorseInventoryScreen screen, MountMenu wardrobe) {
            super(screen.getGuiLeft() + 86, screen.getGuiTop() - 20, 90, 20, target(wardrobe), button -> {
                Minecraft mc = Minecraft.getInstance();
                int page = wardrobe.appearance() ? MountMenu.INVENTORY : MountMenu.APPEARANCE;
                var menu = screen.getMenu();
                if (menu.clickMenuButton(mc.player, page)) {
                    mc.gameMode.handleInventoryButtonClick(menu.containerId, page);
                    button.setMessage(target(wardrobe));
                }
            }, DEFAULT_NARRATION);
        }

        private static Component target(MountMenu wardrobe) {
            return wardrobe.appearance() ? Component.translatable("container.inventory")
                    : Component.translatableWithFallback("gui.rotp_sbr_extras.mount.appearance", "Appearance");
        }
    }
}
