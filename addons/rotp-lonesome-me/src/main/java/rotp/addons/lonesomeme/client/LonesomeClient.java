package rotp.addons.lonesomeme.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;

/** Donor ClientInit and RopeHud; the rope's gauge on vanilla's boss-bar sprites, right of the hotbar. */
@EventBusSubscriber(modid = LonesomeMeAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LonesomeClient {
    private static final ResourceLocation BAR_BACK = ResourceLocation.withDefaultNamespace("boss_bar/yellow_background");
    private static final ResourceLocation BAR_FILL = ResourceLocation.withDefaultNamespace("boss_bar/yellow_progress");
    private static final ResourceLocation BAR_LOW_FILL = ResourceLocation.withDefaultNamespace("boss_bar/red_progress");
    private static final int SPRITE_WIDTH = 182;
    private static final int SPRITE_HEIGHT = 5;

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
        if (mc.player == null || mc.options.hideGui) return;
        LonesomeRopeEntity rope = LonesomeRopeEntity.getRopeOf(mc.player);
        if (!LonesomeHudRules.gaugeShown(LonesomeMeAddon.ownsStand(mc.player), rope != null)) return;
        double total = LonesomeMeAddon.totalRopeLength();
        double remaining = total - Math.min(total, rope.getDeployedLength());
        int x = LonesomeHudRules.gaugeLeft(graphics.guiWidth());
        int width = LonesomeHudRules.gaugeWidth(graphics.guiWidth());
        if (width < 8) return;
        int y = graphics.guiHeight() - LonesomeHudRules.BAR_FROM_BOTTOM;
        bar(graphics, BAR_BACK, x, y, width);
        int filled = (int) Math.round(width * remaining / total);
        if (filled > 0) {
            bar(graphics, remaining / total < 0.2 ? BAR_LOW_FILL : BAR_FILL, x, y, filled);
        }
        String left = String.format("%.0f", remaining);
        Component label = Component.translatable("rotp_lonesomeme.hud.rope_left", left, String.format("%.0f", total));
        if (mc.font.width(label) > width) {
            label = Component.literal(left);
        }
        graphics.drawString(mc.font, label, x, graphics.guiHeight() - LonesomeHudRules.LABEL_FROM_BOTTOM, 0xFFFFFF);
    }

    // a boss bar cut to the width, its right end kept
    private static void bar(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width) {
        graphics.blitSprite(sprite, SPRITE_WIDTH, SPRITE_HEIGHT, 0, 0, x, y, width - 1, SPRITE_HEIGHT);
        graphics.blitSprite(sprite, SPRITE_WIDTH, SPRITE_HEIGHT, SPRITE_WIDTH - 1, 0, x + width - 1, y, 1, SPRITE_HEIGHT);
    }
}
