package rotp.addons.thefool.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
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

    /** The donor's SandHud: the reservoir bar and the counts at the bottom left, the active states above them. */
    private static void renderHud(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !isFoolOwner(mc.player)) {
            return;
        }
        Font font = mc.font;
        SandHudLayout layout = SandHudLayout.of(graphics.guiHeight());
        int x = layout.x();
        int y = layout.sandY();
        int max = Math.max(ClientSandState.reservoirMax, 1);
        int cur = Math.max(Math.min(ClientSandState.reservoir, max), 0);
        int barW = 90;
        graphics.fill(x - 1, layout.barTop(), x + barW + 1, layout.barTop() + 6, 0xAA000000);
        graphics.fill(x, layout.barTop() + 1, x + (int) ((long) barW * cur / max), layout.barTop() + 5, 0xFFE3C16F);
        graphics.drawString(font, Component.translatable("rotp_the_fool.hud.sand", cur, max), x, y, 0xFFE3C16F);
        graphics.drawString(font, Component.translatable("rotp_the_fool.hud.sources",
                ClientSandState.inventoryBlocks, ClientSandState.worldBlocks), x, layout.sourcesY(), 0xFFCCCCCC);
        if (ClientSandState.gliding) {
            graphics.drawString(font, Component.translatable("rotp_the_fool.hud.gliding"), x, layout.glideY(), 0xFFFFFFFF);
        }
        if (ClientSandState.armorActive) {
            graphics.drawString(font, Component.translatable("rotp_the_fool.hud.armor", ClientSandState.armorTicks / 20),
                    x, layout.armorY(), 0xFFFFFFFF);
        }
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
