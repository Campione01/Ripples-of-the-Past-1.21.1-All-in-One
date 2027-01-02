package rotp.addons.bdth.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.data.GhostClientState;

/** The squeeze as the player and others see it: flattened model, narrowed view and closing side bars. */
@EventBusSubscriber(modid = BdthAddon.MOD_ID, value = Dist.CLIENT)
public final class BdthClientEvents {
    private BdthClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientSquash.tick(Minecraft.getInstance().isPaused());
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientSquash.clear();
        GhostClientState.clear();
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        ClientSquash.State state = ClientSquash.get(event.getEntity().getId());
        float thickness;
        if (state != null && (thickness = state.thickness(event.getPartialTick())) < 1.0F) {
            PoseStack matrix = event.getPoseStack();
            float angle = (float) Math.atan2(state.normalX, state.normalZ);
            matrix.mulPose(Axis.YP.rotation(angle));
            matrix.scale(1.0F, 1.0F, thickness);
            matrix.mulPose(Axis.YP.rotation(-angle));
        }
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        Player player = Minecraft.getInstance().player;
        ClientSquash.State state = player != null ? ClientSquash.get(player.getId()) : null;
        if (state != null) {
            event.setFOV(event.getFOV() * (0.6 + 0.4 * state.thickness((float) event.getPartialTick())));
        }
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiEvent.Post event) {
        Player player = Minecraft.getInstance().player;
        ClientSquash.State state = player != null ? ClientSquash.get(player.getId()) : null;
        if (state == null) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        float thickness = state.thickness(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int bar = (int) ((width / 2) * (1.0F - thickness) * 0.97F);
        if (bar > 0) {
            graphics.fill(0, 0, bar, height, -16777216);
            graphics.fill(width - bar, 0, width, height, -16777216);
        }
    }
}
