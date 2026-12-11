package rotp.addons.bdth.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.BdthClientHooks;
import rotp.addons.bdth.client.render.GhostBulletRenderer;
import rotp.addons.bdth.client.render.GhostCrackRenderer;
import rotp.addons.bdth.client.render.GhostObjectRenderer;
import rotp.addons.bdth.item.GhostBookItem;

@EventBusSubscriber(modid = BdthAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BdthClient {
    private BdthClient() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        BdthClientHooks.openGhostBook = BdthClient::openGhostBook;
        BdthClientHooks.openGhostComputer = () -> Minecraft.getInstance().setScreen(new GhostComputerScreen());
        BdthClientHooks.computerResult = lines -> {
            if (Minecraft.getInstance().screen instanceof GhostComputerScreen screen) {
                screen.addResult(lines);
            }
        };
        BdthClientHooks.squash = ClientSquash::start;
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BdthAddon.GHOST_OBJECT.get(), GhostObjectRenderer::new);
        event.registerEntityRenderer(BdthAddon.GHOST_CRACK.get(), GhostCrackRenderer::new);
        event.registerEntityRenderer(BdthAddon.GHOST_BULLET.get(), GhostBulletRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(BdthAddon.POCKET_MENU.get(), ContainerScreen::new);
    }

    /** The donor's four-page written book "Ghost Book" by Emporio, shown in the ordinary book screen. */
    private static void openGhostBook() {
        List<Component> pages = new ArrayList<>();
        for (int i = 1; i <= GhostBookItem.PAGES; ++i) {
            pages.add(Component.translatable("book.burningdownthehouse.page" + i));
        }
        Minecraft.getInstance().setScreen(new BookViewScreen(new BookViewScreen.BookAccess(pages)));
    }
}
