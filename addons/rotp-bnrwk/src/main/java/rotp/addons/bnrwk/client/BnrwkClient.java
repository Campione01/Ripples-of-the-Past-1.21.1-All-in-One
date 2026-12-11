package rotp.addons.bnrwk.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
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
        private static boolean lastSent;

        private GameBus() {}

        // 1.16 UseKeyClient: the rebindable vanilla use key, sent only on a change and only with no screen open
        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getConnection() == null) {
                lastSent = false;
                return;
            }
            boolean down = mc.player != null && mc.screen == null && mc.options.keyUse.isDown();
            if (down != lastSent) {
                lastSent = down;
                PacketDistributor.sendToServer(new UseKeyPayload(down));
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
