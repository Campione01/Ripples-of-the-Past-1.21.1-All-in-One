package rotp.addons.d4c.client;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseAdminPayloads;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;

/**
 * Wires the registry screen: its page among the JoJo menu's Settings (shown only on a server that speaks
 * corpse_admin_v1, to a player who may read the registry), the answers into the one view the screens share, and a
 * clean slate at every log-out.
 */
public final class D4CCorpseAdminClient {
    static final D4CCorpseAdminView VIEW = new D4CCorpseAdminView(new D4CCorpseAdminView.Wire() {
        @Override
        public void query(@Nullable UUID worldId, @Nullable ResourceLocation partId, int page, int pageSize,
                long revision) {
            PacketDistributor.sendToServer(new D4CCorpseAdminPayloads.Query(worldId, partId, page, pageSize, revision));
        }

        @Override
        public void limit(UUID worldId, ResourceLocation partId, int limit, long revision) {
            PacketDistributor.sendToServer(new D4CCorpseAdminPayloads.LimitEdit(worldId, partId, limit, revision));
        }
    });
    @Nullable
    private static Tab tab;

    private D4CCorpseAdminClient() {}

    /** The server reads the registry for level 2 and a single-player world's owner. */
    static boolean available() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = minecraft.getConnection();
        if (minecraft.player == null || connection == null
                || !connection.hasChannel(D4CCorpseAdminPayloads.Query.TYPE)
                || !connection.hasChannel(D4CCorpseAdminPayloads.Reply.TYPE)) {
            return false;
        }
        return minecraft.player.hasPermissions(2) || minecraft.hasSingleplayerServer();
    }

    static void register() {
        if (tab != null) {
            return;
        }
        tab = new Tab(JojoMenuTabs.CATEGORY_SETTINGS) {
            @Override
            public boolean isActive() {
                return super.isActive() && available();
            }

            @Override
            public void renderIcon(GuiGraphics graphics, int x, int y) {
                graphics.renderItem(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()), x, y);
            }
        }.withName(Component.translatable(D4CCorpseAdminPayloads.SCREEN_KEY + "title"))
                .withScreen(t -> new D4CCorpseAdminScreen(t, VIEW));
        D4CCorpseAdminPayloads.installClientHandler(reply -> VIEW.accept(reply.result(), reply.snapshot()));
    }

    @EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(D4CCorpseAdminClient::register);
        }
    }

    @EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
    public static final class Session {
        private Session() {}

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            VIEW.reset();
        }
    }
}
