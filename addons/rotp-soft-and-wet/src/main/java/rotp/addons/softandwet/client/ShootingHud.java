package rotp.addons.softandwet.client;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.Bars;
import rotp.core.client.ui.hud_power.SteelBars;
import rotp.core.client.ui.utils.BlitFloat;

/**
 * Shooting mode's meter right of the crosshair: Explosive Spin, with a star. The meter with its mark is an element of the
 * core's HUD layout.
 */
public final class ShootingHud implements LayeredDraw.Layer {
    public static final String SPIN_METER = "rotp_sw:shooting_spin";
    static final int LENGTH = 41;
    private static final int METER_HEIGHT = SteelBars.WIDTH_MINI;
    private static final ResourceLocation METER = SoftAndWetAddon.id("textures/gui/v1/shooting_meter.png");
    private static final int SPIN = 0x9CD3EA;

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!shown()) {
            return;
        }
        Shooting.State state = Shooting.state(player);
        boolean spinning = state.spinTicks() > 0;

        int width = g.guiWidth();
        int y = SwHudPlacement.barTop(g.guiHeight());
        boolean blinkOn = (player.tickCount / 4) % 2 == 0;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float spin = spinning ? (float) state.spinTicks() / SoftAndWetTuning.SPIN_DURATION : state.spin();
        try (Placement p = HudLayout.place(g, SPIN_METER, spinBox(width, g.guiHeight()))) {
            if (p.shown()) {
                renderSpin(g, width, y, spin, spinning ? blinkOn : spin >= 1F);
            }
        }
        RenderSystem.disableBlend();
    }

    static boolean shown() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || mc.gameMode == null
                || mc.gameMode.getPlayerMode() == GameType.SPECTATOR || !SoftAndWetAddon.hasSoftAndWet(player)) {
            return false;
        }
        return Shooting.state(player) != null && Shooting.isOn(player);
    }

    static boolean softAndWetUser() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && SoftAndWetAddon.hasSoftAndWet(player);
    }

    static HudBox spinBox(int width, int height) {
        int y = SwHudPlacement.barTop(height);
        return HudBox.ofEdges(SwHudPlacement.spinLeft(width), y,
                SwHudPlacement.spinMarkLeft(width, LENGTH) + SwHudPlacement.STAR,
                y + Math.max(SwHudPlacement.BAR_HEIGHT, SwHudPlacement.STAR));
    }

    static void previewSpin(GuiGraphics g, int width, int height) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        renderSpin(g, width, SwHudPlacement.barTop(height), 0.6F, false);
        RenderSystem.disableBlend();
    }

    private static void renderSpin(GuiGraphics g, int width, int y, float spin, boolean lit) {
        int spinX = SwHudPlacement.spinLeft(width);
        renderMeter(g, spinX, y, spin, SPIN);
        if (!lit) {
            g.setColor(0.45F, 0.45F, 0.45F, 0.8F);
        }
        SwHudArt.smallStar(g, SwHudPlacement.spinMarkLeft(width, LENGTH), y);
        g.setColor(1F, 1F, 1F, 1F);
    }

    /**
     * A meter's strip. The new look's is the core mini bar's antique bronze at this length (R775): the empty strip over
     * the grey fill that takes {@code colour} inside its outline. The classic look keeps the official port's mini bar.
     */
    private static void renderMeter(GuiGraphics g, int x, int y, float fill, int colour) {
        if (UiLook.classic()) {
            Bars.renderHorizontalBarMini(g.pose(), x, y, LENGTH, fill, 0, colour, 1F);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // a GuiGraphics.fill before it leaves blending off, and the empty strip is translucent
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        BlitFloat.blit(g.pose(), mc, METER, x, y, LENGTH, METER_HEIGHT, 0,
                0, 0, LENGTH, METER_HEIGHT, LENGTH, 2 * METER_HEIGHT, BlitFloat.NO_TINT);
        int filled = SteelBars.fillEnd(LENGTH, 1, fill) - 1;
        if (filled > 0) {
            BlitFloat.blit(g.pose(), mc, METER, x + 1, y + 1, filled, METER_HEIGHT - 2, 0,
                    1, METER_HEIGHT + 1, filled, METER_HEIGHT - 2, LENGTH, 2 * METER_HEIGHT, 0xFF000000 | colour);
        }
    }
}
