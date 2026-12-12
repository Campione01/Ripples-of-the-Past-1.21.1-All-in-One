package rotp.addons.bnrwk.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.bnrwk.ArmedItems;
import rotp.addons.bnrwk.BnrwkAddon;
import rotp.addons.bnrwk.network.UseKeyPayload;

@EventBusSubscriber(modid = BnrwkAddon.MOD_ID, value = Dist.CLIENT)
public final class BnrwkClient {
    private BnrwkClient() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BnrwkAddon.STAND_ENTITY.get(), BnrwkStandRenderer::new);
        event.registerEntityRenderer(BnrwkAddon.CLOCK_BOMB.get(), ClockBombRenderer::new);
    }

    @SubscribeEvent
    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(ClockBombModel.LAYER, ClockBombModel::createLayer);
    }

    @EventBusSubscriber(modid = BnrwkAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameBus {
        private static ClientPacketListener connection;
        private static boolean lastSent;

        private GameBus() {}

        @SubscribeEvent
        public static void onBeforeClientTick(ClientTickEvent.Pre event) {
            // A vanilla interaction can consume the armed item or open a screen in this tick.
            updateUseKey();
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            updateUseKey();
        }

        private static void updateUseKey() {
            Minecraft mc = Minecraft.getInstance();
            if (connection != mc.getConnection()) {
                connection = mc.getConnection();
                lastSent = false;
            }
            if (connection == null) {
                return;
            }
            boolean down = mc.player != null && mc.screen == null && mc.options.keyUse.isDown()
                    && UseKeyPayload.hasContext(mc.player);
            if (down != lastSent) {
                PacketDistributor.sendToServer(new UseKeyPayload(down));
                lastSent = down;
            }
        }

        @SubscribeEvent
        public static void onTooltip(ItemTooltipEvent event) {
            if (ArmedItems.isArmed(event.getItemStack())) {
                event.getToolTip().add(Component.translatable("tooltip.rotp_bnrwk.armed_item").withStyle(ChatFormatting.RED));
                event.getToolTip().add(Component.translatable("tooltip.rotp_bnrwk.armed_item.hint").withStyle(ChatFormatting.GRAY));
            }
        }
    }
}
