package rotp.addons.mandom.client.rewind;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.presentation.RewindPalette;
import rotp.addons.mandom.presentation.RewindTimeline;
import rotp.core.api.stand.StandSlots;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.powersystem.standpower.StandPower;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * A small pixel watch just right of the crosshair for under a second after the user's own rewind: its second hand
 * snaps back six steps, a faint mark of where it was staying for a moment after each snap. Vanilla sprite drawing
 * only, no frame or glow.
 *
 * <p>Sheet rewind_watch.png, 16x16 frames: 0 the case and dial, 1 to 7 the hand at 12, 11, 10, 9, 8, 7 and 6
 * o'clock (white, tinted with the skin's colour), 8 the centre pin.
 */
final class MandomRewindWatchLayer implements LayeredDraw.Layer {
    static final ResourceLocation ID = MandomAddon.id("rewind_watch");
    /** The watch in the core HUD layout: the crosshair's right-hand stack, where it packs with the other brief marks. */
    static final String HUD_ID = "rotp_mandom:rewind_watch";
    private static final ResourceLocation SHEET = MandomAddon.id("textures/gui/rewind_watch.png");
    private static final int FRAME = 16;
    private static final int SHEET_WIDTH = 9 * FRAME;
    private static final int CASE_FRAME = 0;
    private static final int FIRST_HAND_FRAME = 1;
    private static final int PIN_FRAME = 8;
    /** Left edge of the watch from the screen centre: clear of the crosshair. */
    private static final int OFFSET_X = 10;

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        float age = MandomRewindClient.watchAge(deltaTracker.getGameTimeDeltaPartialTick(false));
        float alpha = RewindTimeline.watchAlpha(age);
        if (alpha <= 0.0F) {
            return;
        }
        HudBox box = box(graphics.guiWidth(), graphics.guiHeight());
        try (Placement p = HudLayout.place(graphics, HUD_ID, box)) {
            if (p.shown()) {
                draw(graphics, box.x(), box.y(), RewindTimeline.watchStep(age), alpha, RewindTimeline.watchTrailAlpha(age),
                        RewindPalette.watchHand(MandomRewindClient.watchRoute()));
            }
        }
    }

    static HudSpec spec() {
        return HudSpec.builder(HUD_ID, MandomAddon.MOD_ID)
                .anchor(HudAnchor.rightOf(HudRef.CROSSHAIR)).stack(HudStack.CROSSHAIR_RIGHT, HudTier.TRANSIENT)
                .tags("stand:mandom")
                .box((HudFrame frame) -> box(frame.width(), frame.height()))
                .visible(() -> RewindTimeline.watchAlpha(MandomRewindClient.watchAge(0.0F)) > 0.0F)
                .relevant(MandomRewindWatchLayer::mandomUser)
                .preview((graphics, frame, box) -> draw(graphics, box.x(), box.y(), RewindTimeline.WATCH_STEPS / 2, 1.0F,
                        0.0F, RewindPalette.watchHand(MandomRewindClient.watchRoute())))
                .build();
    }

    static HudBox box(int guiWidth, int guiHeight) {
        return new HudBox(guiWidth / 2 + OFFSET_X, guiHeight / 2 - FRAME / 2, FRAME, FRAME);
    }

    private static boolean mandomUser() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        for (StandPower power : StandSlots.powers(player)) {
            if (power != null && power.getPowerType() == MandomAddon.MANDOM.get()) {
                return true;
            }
        }
        return false;
    }

    private static void draw(GuiGraphics graphics, int x, int y, int step, float alpha, float trail, int hand) {
        float red = (hand >> 16 & 0xFF) / 255.0F;
        float green = (hand >> 8 & 0xFF) / 255.0F;
        float blue = (hand & 0xFF) / 255.0F;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
        frame(graphics, x, y, CASE_FRAME);
        if (trail > 0.0F) {
            graphics.setColor(red, green, blue, trail);
            frame(graphics, x, y, FIRST_HAND_FRAME + step - 1);
        }
        graphics.setColor(red, green, blue, alpha);
        frame(graphics, x, y, FIRST_HAND_FRAME + step);
        graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
        frame(graphics, x, y, PIN_FRAME);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    private static void frame(GuiGraphics graphics, int x, int y, int frame) {
        graphics.blit(SHEET, x, y, frame * FRAME, 0, FRAME, FRAME, SHEET_WIDTH, FRAME);
    }
}
