package rotp.addons.lonesomeme.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;

/** Donor ClientInit and RopeHud. */
@EventBusSubscriber(modid = LonesomeMeAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LonesomeClient {
    private static final int BAR_WIDTH = 100;
    private static final int BAR_BACK = 0xAA000000;
    private static final int BAR_COLOR = 0xFFB5834A;
    private static final int BAR_LOW_COLOR = 0xFFC0392B;

    private LonesomeClient() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LonesomeMeAddon.ROPE.get(), LonesomeRopeRenderer::new);
        event.registerEntityRenderer(LonesomeMeAddon.ARM.get(), RopeArmRenderer::new);
    }

    @SubscribeEvent
    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAboveAll(LonesomeMeAddon.id("rope_left"), LonesomeClient::renderRopeHud);
    }

    private static void renderRopeHud(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !LonesomeMeAddon.ownsStand(mc.player)) return;
        double total = LonesomeMeAddon.totalRopeLength();
        LonesomeRopeEntity rope = LonesomeRopeEntity.getRopeOf(mc.player);
        double used = rope != null ? Math.min(total, rope.getDeployedLength()) : 0.0;
        double remaining = total - used;
        int x = graphics.guiWidth() - BAR_WIDTH - 8;
        int y = graphics.guiHeight() - 24;
        int filled = (int) Math.round(BAR_WIDTH * remaining / total);
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + 6, BAR_BACK);
        graphics.fill(x, y, x + filled, y + 5, remaining / total < 0.2 ? BAR_LOW_COLOR : BAR_COLOR);
        graphics.drawString(mc.font, Component.translatable("rotp_lonesomeme.hud.rope_left",
                String.format("%.0f", remaining), String.format("%.0f", total)), x, y - 10, 0xFFFFFF);
    }
}
