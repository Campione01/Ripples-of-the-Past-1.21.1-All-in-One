package rotp.addons.scarymonsters.client;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import rotp.addons.scarymonsters.network.ChannelPayload;
import rotp.addons.scarymonsters.network.ScaryMonstersStatePayload;

/**
 * The Scary HUD: the dragon vignette, and (owner 2026-11-26 「更原版風一點」) the channel and the ridden flyer's flight as
 * vanilla's horse jump bar in the theme cyan, where the experience bar is. With neither, the same bar drains through the
 * owner's armed-virus window. The bar holds the core HUD layout's XP slot; the core hides vanilla's experience bar and
 * level while it does.
 */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
public final class ScaryMonstersOverlay implements LayeredDraw.Layer {
    public static final String CHANNEL_BAR = "scary_monsters:channel_bar";
    private static final ResourceLocation DRAGON = ScaryMonstersAddon.id(
            "textures/overlay/dragon_vignette.png");
    // 1.16 DragonFormOverlay faded the vignette in over 160 rendered frames; the same time in game ticks (ScaryHudRules)
    private static long dragonSince = -1L;
    static final int BAR_WIDTH = 182;
    static final int BAR_HEIGHT = 5;

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        float armed = ScaryMonstersStatePayload.armedVirusFraction(minecraft.player,
                deltaTracker.getGameTimeDeltaPartialTick(false));
        if (minecraft.options.hideGui) return;
        if (barShown(minecraft)) {
            try (Placement p = HudLayout.place(graphics, CHANNEL_BAR,
                    new HudBox(barX(graphics), barY(graphics), BAR_WIDTH, BAR_HEIGHT))) {
                if (p.shown()) {
                    boolean channeling = renderChannel(graphics, minecraft);
                    boolean flying = !channeling && renderFlight(graphics, minecraft);
                    if (ScaryHudRules.bar(channeling, flying, armed) == ScaryHudRules.Bar.ARMED) {
                        drawBar(graphics, barX(graphics), barY(graphics), armed, false);
                    }
                }
            }
        }
        if (minecraft.player.hasEffect(ScaryMonstersAddon.DRAGON_FORM) && minecraft.level != null) {
            long now = minecraft.level.getGameTime();
            if (dragonSince < 0L) dragonSince = now;
            // the vignette has no opaque pixel at all; without blending every tinted pixel drew as solid cyan
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            graphics.setColor(1.0F, 1.0F, 1.0F,
                    ScaryHudRules.vignetteAlpha(now - dragonSince, deltaTracker.getGameTimeDeltaPartialTick(false)));
            graphics.blit(
                    DRAGON,
                    0, 0, 0, 0,
                    graphics.guiWidth(), graphics.guiHeight(),
                    graphics.guiWidth(), graphics.guiHeight());
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            return;
        }
        dragonSince = -1L;
    }

    // design 0.6.4 and DESIGN-tool-dinosaur 6.4.2: Make Dinosaur's and the tool skill's channel fills the bar
    private static boolean renderChannel(GuiGraphics graphics, Minecraft minecraft) {
        ChannelPayload channel = ChannelPayload.latest();
        if (channel.totalTicks() <= 0 || minecraft.level == null) return false;
        long elapsed = minecraft.level.getGameTime() - ChannelPayload.startedAt();
        int x = barX(graphics);
        int y = barY(graphics);
        drawBar(graphics, x, y, DinosaurPresentation.channelFraction(elapsed, channel.totalTicks()), false);
        return true;
    }

    // design 0.6.3 (O): the powered flight a ridden quetzalcoatlus or large pteranodon has left; spent, it only glides
    private static boolean renderFlight(GuiGraphics graphics, Minecraft minecraft) {
        if (!(minecraft.player.getVehicle() instanceof ScaryDinosaurEntity mount)) return false;
        int ticks = mount.getFlightStaminaTicks();
        float left = DinosaurPresentation.flightFraction(ticks, mount.getMaxFlightStaminaTicks());
        if (left < 0.0F) return false;
        int x = barX(graphics);
        int y = barY(graphics);
        drawBar(graphics, x, y, left, ticks <= 0);
        return true;
    }

    private static void drawBar(GuiGraphics graphics, int x, int y, float fraction, boolean spent) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        CyanBarSprites.background(graphics, x, y);
        if (spent) CyanBarSprites.cooldown(graphics, x, y);
        else CyanBarSprites.progress(graphics, x, y, DinosaurPresentation.barWidth(fraction));
        RenderSystem.disableBlend();
    }

    /** Where the bar is by default: vanilla's jump meter's place. */
    public static HudBox barBox(int guiWidth, int guiHeight) {
        return new HudBox(guiWidth / 2 - BAR_WIDTH / 2, guiHeight - 32 + 3, BAR_WIDTH, BAR_HEIGHT);
    }

    /** A channel six tenths through. */
    public static void previewBar(GuiGraphics graphics, HudBox box) {
        drawBar(graphics, box.x(), box.y(), 0.6F, false);
    }

    // vanilla Gui.renderJumpMeter's place
    private static int barX(GuiGraphics graphics) {
        return graphics.guiWidth() / 2 - BAR_WIDTH / 2;
    }

    private static int barY(GuiGraphics graphics) {
        return graphics.guiHeight() - 32 + 3;
    }

    /** Whether a cyan bar takes the experience bar's place now. */
    static boolean barShown(Minecraft minecraft) {
        if (minecraft.player == null) return false;
        if (ChannelPayload.latest().totalTicks() > 0) return true;
        if (minecraft.player.getVehicle() instanceof ScaryDinosaurEntity mount && mount.getMaxFlightStaminaTicks() > 0) {
            return true;
        }
        return ScaryMonstersStatePayload.armedVirusFraction(minecraft.player, 0.0F) > 0.0F;
    }

    // a channel cut off by leaving the server would otherwise show, full, on the next server
    @SubscribeEvent
    public static void forgetChannel(ClientPlayerNetworkEvent.LoggingOut event) {
        ChannelPayload.clear();
    }
}
