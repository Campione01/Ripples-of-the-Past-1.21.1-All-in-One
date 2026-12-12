package rotp.addons.thefool.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.TheFoolConfig;
import rotp.addons.thefool.sand.ClientSandState;
import rotp.core.powersystem.standpower.StandPower;

public final class TheFoolClient {
    private TheFoolClient() {}

    @EventBusSubscriber(modid = TheFoolAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(TheFoolAddon.ENTITY.get(), TheFoolRenderer::new);
            event.registerEntityRenderer(TheFoolAddon.SAND_BULLET.get(), NoopRenderer::new);
            event.registerEntityRenderer(TheFoolAddon.SAND_SPIKE.get(), SandSpikeRenderer::new);
            event.registerEntityRenderer(TheFoolAddon.SAND_CLONE.get(), SandCloneRenderer::new);
        }

        @SubscribeEvent
        public static void registerGuiLayers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.HOTBAR, TheFoolAddon.id("sand_hud"), TheFoolClient::renderHud);
        }
    }

    @EventBusSubscriber(modid = TheFoolAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            tickGlide();
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientSandState.reset();
        }
    }

    static boolean isFoolOwner(LocalPlayer player) {
        StandPower power = StandPower.get(player);
        return power != null && power.getPowerType() == TheFoolAddon.STAND.get();
    }

    private static final ResourceLocation BAR_BACK = ResourceLocation.withDefaultNamespace("boss_bar/yellow_background");
    private static final ResourceLocation BAR_FILL = ResourceLocation.withDefaultNamespace("boss_bar/yellow_progress");
    private static final int SPRITE_WIDTH = 182;

    /**
     * The donor's SandHud, under the chat at the bottom left (SandHudLayout): the active states, the sand count, the
     * sand bar on vanilla's boss-bar sprites and the sand within reach. Before the summon only the count and the bar.
     */
    private static void renderHud(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui
                || !SandHudLayout.shown(isFoolOwner(mc.player), mc.player.isCreative())) {
            return;
        }
        Font font = mc.font;
        SandHudLayout layout = SandHudLayout.of(graphics.guiWidth(), graphics.guiHeight());
        int x = layout.x();
        int width = layout.width();
        if (width < 24) {
            return;
        }
        int max = Math.max(ClientSandState.reservoirMax, 1);
        int cur = Math.max(Math.min(ClientSandState.reservoir, max), 0);
        int barW = layout.barWidth();
        bar(graphics, BAR_BACK, x, layout.barTop(), barW);
        int filled = (int) ((long) barW * cur / max);
        if (filled > 0) {
            bar(graphics, BAR_FILL, x, layout.barTop(), filled);
        }
        Component sand = Component.translatable("rotp_the_fool.hud.sand", cur, max);
        drawFitting(graphics, font, sand, Component.literal(cur + "/" + max), x, layout.sandY(), width, 0xFFE3C16F);
        StandPower power = StandPower.get(mc.player);
        if (!SandHudLayout.full(power != null && power.isSummoned())) {
            return;
        }
        Component sources = Component.translatable("rotp_the_fool.hud.sources",
                ClientSandState.inventoryBlocks, ClientSandState.worldBlocks);
        if (font.width(sources) <= width) {
            graphics.drawString(font, sources, x, layout.sourcesY(), 0xFFCCCCCC);
        }
        int statusX = x;
        if (ClientSandState.armorActive) {
            Component armor = Component.translatable("rotp_the_fool.hud.armor",
                    SandHudLayout.seconds(ClientSandState.armorTicks));
            graphics.drawString(font, armor, statusX, layout.statusY(), 0xFFFFFFFF);
            statusX += font.width(armor) + 6;
        }
        if (ClientSandState.gliding) {
            Component glide = Component.translatable("rotp_the_fool.hud.gliding");
            if (statusX + font.width(glide) <= x + width || statusX == x) {
                graphics.drawString(font, glide, statusX, layout.statusY(), 0xFFFFFFFF);
            }
        }
    }

    private static void drawFitting(GuiGraphics graphics, Font font, Component text, Component compact, int x, int y,
            int width, int color) {
        graphics.drawString(font, font.width(text) <= width ? text : compact, x, y, color);
    }

    // a boss bar cut to the width, its right end kept
    private static void bar(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width) {
        graphics.blitSprite(sprite, SPRITE_WIDTH, SandHudLayout.BAR_HEIGHT, 0, 0, x, y, width - 1, SandHudLayout.BAR_HEIGHT);
        graphics.blitSprite(sprite, SPRITE_WIDTH, SandHudLayout.BAR_HEIGHT, SPRITE_WIDTH - 1, 0, x + width - 1, y, 1,
                SandHudLayout.BAR_HEIGHT);
    }

    /** The donor's ClientGlide: the local player's own motion while the server says it glides; no flight privilege is used. */
    private static void tickGlide() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !ClientSandState.gliding || player.onGround() || player.isInWater() || player.isPassenger()) {
            return;
        }
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        boolean improved = ClientSandState.glideImproved;
        double fall = improved ? cfg.glideFallSpeedImproved.get() : cfg.glideFallSpeed.get();
        double speed = improved ? cfg.glideSpeedImproved.get() : cfg.glideSpeed.get();
        Vec3 motion = player.getDeltaMovement();
        double y = Math.max(motion.y, -fall);
        Vec3 look = player.getLookAngle();
        double horiz = Math.sqrt(look.x * look.x + look.z * look.z);
        double forward = player.input != null && player.input.forwardImpulse < 0.0F ? 0.35 : 1.0;
        double tx = horiz > 1.0E-4 ? look.x / horiz * speed * forward : 0.0;
        double tz = horiz > 1.0E-4 ? look.z / horiz * speed * forward : 0.0;
        double nx = motion.x + (tx - motion.x) * 0.2;
        double nz = motion.z + (tz - motion.z) * 0.2;
        y += look.y > 0.0 ? look.y * 0.03 : 0.0;
        y = Math.max(y, -fall * (look.y < -0.5 ? 1.8 : 1.0));
        player.setDeltaMovement(nx, y, nz);
        player.fallDistance = 0.0F;
    }
}
