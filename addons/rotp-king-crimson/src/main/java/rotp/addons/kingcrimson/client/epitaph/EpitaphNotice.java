package rotp.addons.kingcrimson.client.epitaph;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.network.EpitaphNoticePayload;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;

/**
 * The sign on the screen of a player who is told that a prediction of Epitaph is aimed at him (EPITAPH-ARCH 3.7): one
 * line of text at the top, under the boss bars, for as long as the server says so. It is an element of the core's HUD
 * layout, in its top-centre stack.
 */
@OnlyIn(Dist.CLIENT)
public final class EpitaphNotice implements LayeredDraw.Layer {
    public static final String NOTICE = "rotp_kingcrimson:epitaph_notice";
    public static final Component TEXT = Component.translatable("rotp_kingcrimson.message.epitaph_foreseen");
    private static final int CRIMSON = 0xFFDC143C;
    /** The prediction the local player is told of, -1 for none. */
    private static int session = -1;

    /** From the network handler, on the client thread. */
    public static void accept(EpitaphNoticePayload payload) {
        if (payload.on()) {
            session = payload.session();
        } else if (session == payload.session()) {
            session = -1;
        }
    }

    /** Whether the prediction of this number is one the local player is told of: it is not his own. */
    public static boolean isOf(int id) {
        return session == id;
    }

    /** The player left the server: nothing is aimed at him. */
    public static void clear() {
        session = -1;
    }

    public static boolean shown() {
        Minecraft minecraft = Minecraft.getInstance();
        return session >= 0 && minecraft.player != null && !minecraft.options.hideGui;
    }

    public static HudBox box(int guiWidth, int textWidth) {
        return new HudBox(guiWidth / 2 - textWidth / 2, EpitaphHudPlacement.NOTICE_TOP, textWidth, 9);
    }

    public static void draw(GuiGraphics graphics) {
        graphics.drawCenteredString(Minecraft.getInstance().font, TEXT, graphics.guiWidth() / 2,
                EpitaphHudPlacement.NOTICE_TOP, CRIMSON);
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (!shown()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        try (Placement p = HudLayout.place(graphics, NOTICE, box(graphics.guiWidth(), minecraft.font.width(TEXT)))) {
            if (p.shown()) {
                draw(graphics);
            }
        }
    }
}
