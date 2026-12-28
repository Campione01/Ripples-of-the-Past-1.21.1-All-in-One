package rotp.addons.killerqueen.client.btd;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.config.client.StandToggle;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A player host's HUD (DESIGN-btd.md 4.6): Killer Queen's eye at the top of the screen while it is in him, filling as
 * someone's gaze or stay builds towards a trigger, and once, at the lodge, the title that tells him whose it is. Both
 * are elements of the core's HUD layout, in its top-centre stack under the boss bars; the title shrinks to the screen's
 * width.
 */
@OnlyIn(Dist.CLIENT)
public final class BtdHostHudLayer implements LayeredDraw.Layer {
    public static final String HOST_EYE = "rotp_zkq:btd_host_eye";
    public static final String IDENTITY = "rotp_zkq:btd_identity";
    private static final float ICON = BtdHudPlacement.EYE;

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        if (BtdLook.hostLodged()) {
            try (Placement p = HudLayout.place(graphics, HOST_EYE, eyeBox(graphics.guiWidth()))) {
                if (p.shown()) {
                    eye(graphics, eyeBox(graphics.guiWidth()), BtdLook.hostProgress());
                }
            }
        }
        identity(graphics, minecraft.font, partialTick);
    }

    public static void registerLayout() {
        HudLayout.register(HudSpec.builder(HOST_EYE, KillerQueenAddon.MOD_ID)
                .anchor(HudAnchor.TOP_CENTRE).stack(HudStack.TOP_CENTRE, HudTier.PERSISTENT).tags("any")
                .box(frame -> eyeBox(frame.width()))
                .visible(() -> !Minecraft.getInstance().options.hideGui && BtdLook.hostLodged())
                .preview((graphics, frame, box) -> eye(graphics, box, 0.4F))
                .build());
        HudLayout.register(HudSpec.builder(IDENTITY, KillerQueenAddon.MOD_ID)
                .anchor(HudAnchor.TOP_CENTRE).stack(HudStack.TOP_CENTRE, HudTier.TRANSIENT).tags("any")
                .box(frame -> identityBox(frame.width(), frame.height(), frame.textWidth(title(nameOrSample()))))
                .visible(() -> !Minecraft.getInstance().options.hideGui && BtdLook.identityName() != null
                        && BtdLook.identityAge(0.0F) >= 0.0F)
                .preview((graphics, frame, box) -> drawTitle(graphics, Minecraft.getInstance().font,
                        title(nameOrSample()), 255))
                .build());
    }

    // beside every toggle the row can show, in the look the player chose
    static HudBox eyeBox(int guiWidth) {
        return BtdHudPlacement.eyeBox(guiWidth,
                CoreHudLayout.standToggles(StandToggle.values().length, UiLook.classic(), guiWidth));
    }

    // the title as drawn: centred, scaled to the screen's width, a line of 9 at that scale
    static HudBox identityBox(int guiWidth, int guiHeight, int textWidth) {
        float scale = BtdHudPlacement.identityScale(textWidth, guiWidth);
        int width = Mth.ceil(textWidth * scale);
        return new HudBox(guiWidth / 2 - width / 2, (int) BtdHudPlacement.identityTop(guiHeight), width,
                Mth.ceil(9 * scale));
    }

    private static String nameOrSample() {
        String name = BtdLook.identityName();
        if (name != null) {
            return name;
        }
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null ? minecraft.player.getGameProfile().getName() : "Kira";
    }

    private static Component title(String name) {
        return Component.translatable("rotp_zkq.bites_the_dust.client.identity", name);
    }

    private static void eye(GuiGraphics graphics, HudBox box, float hostProgress) {
        float cx = box.x() + ICON / 2.0F;
        float top = box.y();
        BtdScreen.image(graphics, BtdScreen.EYE_MARK, cx, top + ICON / 2.0F, ICON, ICON, 0.0F,
                0.55F, 0.45F, 0.6F, 0.8F);
        float progress = Mth.clamp(hostProgress, 0.0F, 1.0F);
        if (progress > 0.0F) {
            // the lower part of the eye in full colour, as high as the gaze or the stay has come
            float filled = ICON * progress;
            BtdScreen.image(graphics, BtdScreen.EYE_MARK, 0.0F, 1.0F - progress, 1.0F, 1.0F,
                    cx, top + ICON - filled / 2.0F, ICON, filled, 0.0F, 1.0F, 0.45F, 0.85F, 1.0F);
        }
    }

    private static void identity(GuiGraphics graphics, Font font, float partialTick) {
        float age = BtdLook.identityAge(partialTick);
        String name = BtdLook.identityName();
        if (age < 0.0F || name == null) {
            return;
        }
        float alpha = Math.min(BtdScreen.ramp(age, 0.0F, 0.12F), 1.0F - BtdScreen.ramp(age, 0.8F, 1.0F));
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (a < 8) {
            return;
        }
        Component title = title(name);
        try (Placement p = HudLayout.place(graphics, IDENTITY,
                identityBox(graphics.guiWidth(), graphics.guiHeight(), font.width(title)))) {
            if (p.shown()) {
                drawTitle(graphics, font, title, a);
            }
        }
    }

    private static void drawTitle(GuiGraphics graphics, Font font, Component title, int a) {
        float scale = BtdHudPlacement.identityScale(font.width(title), graphics.guiWidth());
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(graphics.guiWidth() / 2.0F, BtdHudPlacement.identityTop(graphics.guiHeight()), BtdScreen.DEPTH);
        pose.scale(scale, scale, 1.0F);
        graphics.drawString(font, title, -font.width(title) / 2, 0, (a << 24) | 0xF2B8FF, true);
        pose.popPose();
        graphics.flush();
    }
}
