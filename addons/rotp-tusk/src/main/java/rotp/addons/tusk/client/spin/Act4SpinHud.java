package rotp.addons.tusk.client.spin;

import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskHudLayout;
import rotp.addons.tusk.client.act1.Act1ClientEvents;
import rotp.addons.tusk.state.TuskState;

/** ACT4's HUD: the nail cooldowns and the cavalry Golden Spin bar, flickering while golden (0.8.0 Act4SpinHud). */
public final class Act4SpinHud {
    private static final ResourceLocation ATLAS = TuskAddon.id("textures/gui/cavalry_spin.png");
    private static final int MAX_SPIN = 800;

    private Act4SpinHud() {}

    @Nullable
    private static TuskState state() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || mc.options.hideGui
                || !TuskAddon.isTuskUser(player)) {
            return null;
        }
        TuskState state = TuskAddon.state(player);
        return state != null && state.getAct() == TuskAddon.ACT_4 ? state : null;
    }

    private static void render(GuiGraphics gui, DeltaTracker delta) {
        TuskState state = state();
        if (state == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int width = gui.guiWidth();
        int height = gui.guiHeight();
        int x = TuskHudLayout.x(width);
        Act1ClientEvents.renderNailCooldowns(gui, state, x, TuskHudLayout.nailsY(mc.gui, height));
        int y = TuskHudLayout.spinY(mc.gui, height);
        int fill = state.getCavalrySpin() * 180 / MAX_SPIN;
        int stage = state.isInfiniteSpinning() ? mc.player.tickCount / 2 % 6 * 6 : 0;
        gui.blit(ATLAS, x, y, 0, 135, 182, 5);
        for (int drawn = 0; drawn < fill; drawn += 6) {
            gui.blit(ATLAS, x + 1 + drawn, y + 1, 1 + stage, 140, Math.min(6, fill - drawn), 3);
        }
        TuskHudLayout.reserve(mc.gui, height, y - 1);
    }

    @EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.VEHICLE_HEALTH, TuskAddon.id("cavalry_spin"), Act4SpinHud::render);
        }

        private Registration() {}
    }
}
