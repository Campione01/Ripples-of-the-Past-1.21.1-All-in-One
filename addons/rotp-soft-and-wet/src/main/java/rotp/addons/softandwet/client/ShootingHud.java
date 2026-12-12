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
import rotp.core.client.ui.hud_power.Bars;

/**
 * Shooting mode's meters flank the crosshair. Heat uses a flame or warning mark on the left, and Explosive Spin
 * uses a star on the right. Each state transition is reported separately by the shooting action bar.
 */
public final class ShootingHud implements LayeredDraw.Layer {
    static final int LENGTH = 41;
    private static final int HEAT_COLD = 0xFFFFFF;
    private static final int HEAT_HOT = 0xE8402A;
    private static final int SPIN = 0x9CD3EA;
    private static final ResourceLocation WARNING =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/sprites/warning.png");
    private static final ResourceLocation FLAME = ResourceLocation.withDefaultNamespace("textures/particle/flame.png");

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || mc.gameMode == null
                || mc.gameMode.getPlayerMode() == GameType.SPECTATOR || !SoftAndWetAddon.hasSoftAndWet(player)) {
            return;
        }
        Shooting.State state = Shooting.state(player);
        if (state == null || !Shooting.isOn(player)) {
            return;
        }
        boolean overheated = state.overheated();
        boolean spinning = state.spinTicks() > 0;

        int width = g.guiWidth();
        int heatX = SwHudPlacement.heatLeft(width, LENGTH);
        int y = SwHudPlacement.barTop(g.guiHeight());
        int heatMarkX = SwHudPlacement.heatMarkLeft(width, LENGTH);
        int markY = y + (SwHudPlacement.BAR_HEIGHT - SwHudPlacement.MARK) / 2;
        boolean blinkOn = (player.tickCount / 4) % 2 == 0;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float heat = state.heat();
        int heatColour = overheated ? HEAT_HOT : SwHudArt.lerpColour(0xFF000000 | HEAT_COLD, 0xFF000000 | HEAT_HOT, heat);
        float heatAlpha = overheated && !blinkOn ? 0.55F : 1F;
        Bars.renderHorizontalBarMini(g.pose(), heatX, y, LENGTH, heat, 0, heatColour & 0xFFFFFF, heatAlpha);
        if (overheated) {
            g.blit(WARNING, heatMarkX, markY, 8, 8, 0, 0, 16, 16, 16, 16);
            int mark = heatX + Math.round(LENGTH * (float) SoftAndWetTuning.SHOOTING_OVERHEAT_RELEASE
                    / SoftAndWetTuning.SHOOTING_METER_MAX);
            g.fill(mark, y - 1, mark + 1, y + Bars.HORIZONTAL_WIDTH_MINI + 1, 0xD0FFFFFF);
        }
        else {
            g.blit(FLAME, heatMarkX, markY, 0, 0, 8, 8, 8, 8);
        }
        int spinX = SwHudPlacement.spinLeft(width);
        float spin = spinning ? (float) state.spinTicks() / SoftAndWetTuning.SPIN_DURATION : state.spin();
        Bars.renderHorizontalBarMini(g.pose(), spinX, y, LENGTH, spin, 0, SPIN, 1F);
        boolean lit = spinning ? blinkOn : spin >= 1F;
        if (!lit) {
            g.setColor(0.45F, 0.45F, 0.45F, 0.8F);
        }
        SwHudArt.smallStar(g, SwHudPlacement.spinMarkLeft(width, LENGTH), y);
        g.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }
}
