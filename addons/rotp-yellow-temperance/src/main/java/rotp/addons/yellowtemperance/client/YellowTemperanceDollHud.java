package rotp.addons.yellowtemperance.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import rotp.core.client.ui.HudEntityDepth;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;

/**
 * The 1.16 "Check Disguise Status" doll ({@code com.TheChaYe.rotp_yellowtemperance.events.DollRenderer}): while
 * Yellow Temperance is out and the doll toggle is on, the player's own model — wearing whatever disguise is active —
 * is drawn in first person, 10 GUI pixels per block, facing the viewer, full-bright and without a shadow. 1.16 stood it
 * at 90% of the screen's height, on the held item's name; it stands on the hotbar now, in the gap between the hearts
 * and the food, as an element of the core's HUD layout.
 *
 * <p>Drawn through the vanilla inventory entity path. Its depth flip keeps the model's handedness under the 1.21 GUI
 * projection (the donor's unflipped transform shows a mirrored doll there), so the pose turns an extra half circle
 * to keep the front toward the viewer.</p>
 */
public final class YellowTemperanceDollHud
        implements LayeredDraw.Layer {
    public static final String DOLL = "rotp_yellowtemperance:doll";
    private static final float SCALE = 10.0F;
    // a standing player is 1.8 blocks: 18 pixels at this scale
    private static final int HEIGHT = 18;
    private static final int HALF_WIDTH = 4;

    @Override
    public void render(
            GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (minecraft.options.hideGui
                || player == null
                || player.isSpectator()
                || !minecraft.options.getCameraType().isFirstPerson()) {
            return;
        }
        YellowTemperanceVisuals.RenderState state =
                YellowTemperanceVisuals.resolve(
                        player,
                        deltaTracker.getGameTimeDeltaPartialTick(false));
        if (state == null
                || !state.disguise().doll()) {
            return;
        }
        HudBox box = box(graphics.guiWidth(), graphics.guiHeight());
        try (Placement p = HudLayout.place(graphics, DOLL, box)) {
            if (p.shown()) {
                HudEntityDepth.draw(graphics, () -> drawDoll(graphics, box, player));
            }
        }
    }

    /** Above the hotbar, centred, feet on the hotbar's top edge less one. */
    public static HudBox box(int guiWidth, int guiHeight) {
        return new HudBox(guiWidth / 2 - HALF_WIDTH, guiHeight - 41, 2 * HALF_WIDTH, HEIGHT);
    }

    public static boolean shown() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (minecraft.options.hideGui || player == null || player.isSpectator()
                || !minecraft.options.getCameraType().isFirstPerson()) {
            return false;
        }
        YellowTemperanceVisuals.RenderState state = YellowTemperanceVisuals.resolve(player, 1.0F);
        return state != null && state.disguise().doll();
    }

    public static void preview(GuiGraphics graphics, HudBox box) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            drawDoll(graphics, box, player);
        }
    }

    // the inventory path stands the model with its feet on the point it is given
    private static void drawDoll(GuiGraphics graphics, HudBox box, LocalPlayer player) {
        Quaternionf pose = new Quaternionf()
                .rotateZ(Mth.PI)
                .rotateY((player.getYRot() + 180.0F) * Mth.DEG_TO_RAD);
        // a disguise larger than a player (an iron golem's) would spill out of the box and over the bars beside it
        var drawn = YellowTemperanceDisguiseLayer.drawnAs(player);
        float fit = drawn == null ? 1.0F
                : YellowTemperanceDollFit.fit(drawn.getBbWidth(), drawn.getBbHeight(), SCALE, 2 * HALF_WIDTH, HEIGHT);
        InventoryScreen.renderEntityInInventory(
                graphics,
                box.x() + HALF_WIDTH,
                box.bottom(),
                SCALE * fit,
                new Vector3f(),
                pose,
                null,
                player);
    }
}
