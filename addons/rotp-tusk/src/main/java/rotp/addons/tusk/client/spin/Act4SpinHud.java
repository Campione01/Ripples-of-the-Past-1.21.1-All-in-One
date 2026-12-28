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
import rotp.addons.tusk.client.TuskSteelBars;
import rotp.addons.tusk.client.act1.Act1ClientEvents;
import rotp.addons.tusk.client.act1.NailHud;
import rotp.addons.tusk.state.TuskState;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.BarReadout;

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

    public static boolean shown() {
        return state() != null;
    }

    // the nails are the nail bar's element (TuskHudLayout.NAIL_BAR) and the spin bar its own; each one in place keeps
    // its rows over the status bars, the higher one's when both are
    private static void render(GuiGraphics gui, DeltaTracker delta) {
        TuskState state = state();
        if (state == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int width = gui.guiWidth();
        int height = gui.guiHeight();
        int x = TuskHudLayout.x(width);
        int nailsY = TuskHudLayout.nailsY(mc.gui, height);
        int y = TuskHudLayout.spinY(mc.gui, height);
        boolean nailsInPlace = false;
        try (Placement p = HudLayout.place(gui, TuskHudLayout.NAIL_BAR, TuskHudLayout.nailBox(x, nailsY,
                TuskHudLayout.countWidth(BarReadout.visibility(), mc.font.width(TuskHudLayout.COUNT_SAMPLE)),
                mc.font.lineHeight))) {
            if (p.shown()) {
                Act1ClientEvents.renderNailCooldowns(gui, state, x, nailsY);
                nailsInPlace = !p.moved();
            }
        }
        try (Placement p = HudLayout.place(gui, TuskHudLayout.CAVALRY_SPIN, TuskHudLayout.spinBox(x, y))) {
            if (p.shown()) {
                int stage = state.isInfiniteSpinning() ? mc.player.tickCount / 2 % 6 * 6 : 0;
                renderSpin(gui, x, y, state.getCavalrySpin() * 180 / MAX_SPIN, stage);
                if (!p.moved()) {
                    TuskHudLayout.reserve(mc.gui, height, y - 1);
                    return;
                }
            }
        }
        if (nailsInPlace) {
            TuskHudLayout.reserve(mc.gui, height, nailsY - NailHud.CHARGE_OFFSET);
        }
    }

    // stage: the 0.8.x hatch frame's column (0, 6 .. 30); the new look steps its own hatch a column a frame
    private static void renderSpin(GuiGraphics gui, int x, int y, int fill, int stage) {
        if (!UiLook.classic()) {
            TuskSteelBars.spin(gui, x, y, fill, stage / 6);
            return;
        }
        gui.blit(ATLAS, x, y, 0, 135, 182, 5);
        for (int drawn = 0; drawn < fill; drawn += 6) {
            gui.blit(ATLAS, x + 1 + drawn, y + 1, 1 + stage, 140, Math.min(6, fill - drawn), 3);
        }
    }

    @EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.VEHICLE_HEALTH, TuskAddon.id("cavalry_spin"), Act4SpinHud::render);
            HudLayout.register(HudSpec.builder(TuskHudLayout.CAVALRY_SPIN, TuskAddon.MOD_ID)
                    .anchor(HudAnchor.above(HudRef.STATUS_TOP)).statusRow(HudRef.STATUS_TOP).tags("stand:tusk")
                    .box(frame -> TuskHudLayout.spinBox(TuskHudLayout.x(frame.width()),
                            TuskHudLayout.spinY(frame.height(), frame.leftHeight(), frame.rightHeight())))
                    .visible(Act4SpinHud::shown).relevant(TuskHudLayout::tuskUser)
                    .preview((graphics, frame, box) -> renderSpin(graphics, box.x(), box.y(), 120, 0)).build());
        }

        private Registration() {}
    }
}
