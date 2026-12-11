package rotp.addons.softandwet.client;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.client.ui.hud_power.Bars;

/**
 * Shooting mode's HUD (DESIGN.md 6.4): two of the core's mini bars under the crosshair, where the core draws its windup.
 * Upper: heat, white to red; while overheated it is red, blinks, and the core's warning sign stands at its left.
 * Lower: explosive spin in Soft and Wet's light blue; while the spin runs it shows the time left and a yellow star at
 * its end blinks. Entering overheat and starting the spin also say so once on the vanilla action bar. Drawn only while
 * shooting mode is on; nothing else of shooting mode draws on the screen.
 */
public final class ShootingHud implements LayeredDraw.Layer {
    static final int LENGTH = 41;
    private static final int HEAT_COLD = 0xFFFFFF;
    private static final int HEAT_HOT = 0xE8402A;
    private static final int SPIN = 0x9CD3EA;
    private static final ResourceLocation WARNING =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/sprites/warning.png");

    private boolean wasOverheated;
    private boolean wasSpinning;

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || mc.gameMode == null
                || mc.gameMode.getPlayerMode() == GameType.SPECTATOR || !SoftAndWetAddon.hasSoftAndWet(player)) {
            wasOverheated = wasSpinning = false;
            return;
        }
        Shooting.State state = Shooting.state(player);
        if (state == null || !Shooting.isOn(player)) {
            wasOverheated = wasSpinning = false;
            return;
        }
        boolean overheated = state.overheated();
        boolean spinning = state.spinTicks() > 0;
        if (overheated && !wasOverheated) {
            mc.gui.setOverlayMessage(Component.translatable("rotp_sw.shooting.overheat"), false);
        }
        if (spinning && !wasSpinning) {
            mc.gui.setOverlayMessage(Component.translatable("rotp_sw.shooting.explosive_spin"), false);
        }
        wasOverheated = overheated;
        wasSpinning = spinning;

        int x = (g.guiWidth() - LENGTH) / 2;
        int y = g.guiHeight() / 2 + 10;
        boolean blinkOn = (player.tickCount / 4) % 2 == 0;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float heat = state.heat();
        int heatColour = overheated ? HEAT_HOT : SwHudArt.lerpColour(0xFF000000 | HEAT_COLD, 0xFF000000 | HEAT_HOT, heat);
        float heatAlpha = overheated && !blinkOn ? 0.55F : 1F;
        Bars.renderHorizontalBarMini(g.pose(), x, y, LENGTH, heat, 0, heatColour & 0xFFFFFF, heatAlpha);
        if (overheated) {
            // the core's warning sign, at half size, left of the heat bar
            g.blit(WARNING, x - 10, y - 2, 8, 8, 0, 0, 16, 16, 16, 16);
            // the release mark: shooting comes back below half heat
            int mark = x + Math.round(LENGTH * (float) SoftAndWetTuning.SHOOTING_OVERHEAT_RELEASE
                    / SoftAndWetTuning.SHOOTING_METER_MAX);
            g.fill(mark, y - 1, mark + 1, y + Bars.HORIZONTAL_WIDTH_MINI + 1, 0xD0FFFFFF);
        }
        int sy = y + Bars.HORIZONTAL_WIDTH_MINI + 2;
        float spin = spinning ? (float) state.spinTicks() / SoftAndWetTuning.SPIN_DURATION : state.spin();
        Bars.renderHorizontalBarMini(g.pose(), x, sy, LENGTH, spin, 0, SPIN, 1F);
        if (spinning && blinkOn || !spinning && spin >= 1F) {
            SwHudArt.smallStar(g, x + LENGTH + 2, sy);
        }
        RenderSystem.disableBlend();
    }
}
