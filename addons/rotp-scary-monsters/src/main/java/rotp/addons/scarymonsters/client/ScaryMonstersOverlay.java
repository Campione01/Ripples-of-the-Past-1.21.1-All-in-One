package rotp.addons.scarymonsters.client;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.addons.scarymonsters.network.ChannelPayload;

/**
 * The Scary HUD: the dragon vignette, and (owner 2026-11-26 「更原版風一點」) the channel and the ridden flyer's flight as
 * vanilla's horse jump bar in the theme cyan, where the experience bar is, with the channel's line in the action bar.
 */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
public final class ScaryMonstersOverlay implements LayeredDraw.Layer {
    private static final ResourceLocation DRAGON = ScaryMonstersAddon.id(
            "textures/overlay/dragon_vignette.png");
    // 1.16 DragonFormOverlay: the vignette fades in over 160 rendered frames from the moment Dragon Form starts
    private static final int FADE_IN_FRAMES = 160;
    private static int dragonFrames;
    static final int BAR_WIDTH = 182;
    static final int BAR_HEIGHT = 5;
    private static final ResourceLocation JUMP_BAR_COOLDOWN = ResourceLocation.withDefaultNamespace("hud/jump_bar_cooldown");
    private static int shownChannel;

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        showChannelLine(minecraft);
        if (minecraft.options.hideGui) return;
        boolean channeling = renderChannel(graphics, minecraft);
        if (!channeling) renderFlight(graphics, minecraft);
        if (minecraft.player.hasEffect(ScaryMonstersAddon.DRAGON_FORM)) {
            if (dragonFrames < FADE_IN_FRAMES) dragonFrames++;
            // the vignette has no opaque pixel at all; without blending every tinted pixel drew as solid cyan
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            graphics.setColor(1.0F, 1.0F, 1.0F, (float) dragonFrames / FADE_IN_FRAMES);
            graphics.blit(
                    DRAGON,
                    0, 0, 0, 0,
                    graphics.guiWidth(), graphics.guiHeight(),
                    graphics.guiWidth(), graphics.guiHeight());
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            return;
        }
        dragonFrames = 0;
    }

    /** Each channel's line once, in vanilla's action bar (no box of our own). */
    private static void showChannelLine(Minecraft minecraft) {
        int received = ChannelPayload.received();
        if (received == shownChannel) return;
        shownChannel = received;
        ChannelPayload channel = ChannelPayload.latest();
        if (channel.totalTicks() > 0 && !channel.line().getString().isEmpty()) {
            minecraft.gui.setOverlayMessage(channel.line(), false);
        }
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
    private static void renderFlight(GuiGraphics graphics, Minecraft minecraft) {
        if (!(minecraft.player.getVehicle() instanceof ScaryDinosaurEntity mount)) return;
        int ticks = mount.getFlightStaminaTicks();
        float left = DinosaurPresentation.flightFraction(ticks, mount.getMaxFlightStaminaTicks());
        if (left < 0.0F) return;
        int x = barX(graphics);
        int y = barY(graphics);
        drawBar(graphics, x, y, left, ticks <= 0);
    }

    private static void drawBar(GuiGraphics graphics, int x, int y, float fraction, boolean spent) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        CyanBarSprites.background(graphics, x, y);
        if (spent) graphics.blitSprite(JUMP_BAR_COOLDOWN, x, y, BAR_WIDTH, BAR_HEIGHT);
        else CyanBarSprites.progress(graphics, x, y, DinosaurPresentation.barWidth(fraction));
        RenderSystem.disableBlend();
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
        return minecraft.player.getVehicle() instanceof ScaryDinosaurEntity mount && mount.getMaxFlightStaminaTicks() > 0;
    }

    // as vanilla's jump bar does, ours hides the experience bar and its level number while it shows
    @SubscribeEvent
    public static void hideExperience(RenderGuiLayerEvent.Pre event) {
        ResourceLocation layer = event.getName();
        if ((layer.equals(VanillaGuiLayers.EXPERIENCE_BAR) || layer.equals(VanillaGuiLayers.EXPERIENCE_LEVEL))
                && barShown(Minecraft.getInstance())) {
            event.setCanceled(true);
        }
    }

    // a channel cut off by leaving the server would otherwise show, full, on the next server
    @SubscribeEvent
    public static void forgetChannel(ClientPlayerNetworkEvent.LoggingOut event) {
        ChannelPayload.clear();
    }
}
