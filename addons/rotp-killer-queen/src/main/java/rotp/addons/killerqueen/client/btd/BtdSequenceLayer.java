package rotp.addons.killerqueen.client.btd;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The rewind as the one who remembers sees it (DESIGN-btd.md 4.5), over everything else on the screen: it is the top
 * GUI layer and draws {@link BtdSequenceTimeline}'s steps at their depth within it. F1 hides it; its time runs on.
 */
@OnlyIn(Dist.CLIENT)
public final class BtdSequenceLayer implements LayeredDraw.Layer {
    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        BtdLook.Sequence sequence = BtdLook.sequence();
        if (sequence == null || Minecraft.getInstance().options.hideGui) {
            return;
        }
        float t = BtdLook.sequenceTime(sequence, deltaTracker.getGameTimeDeltaPartialTick(true));
        for (BtdSequenceTimeline.Step step : BtdSequenceTimeline.frame(sequence.kind(), sequence.cinematic(), t,
                sequence.fromDayTime(), sequence.toDayTime(), graphics.guiWidth(), graphics.guiHeight())) {
            switch (step.op()) {
                case FILL -> BtdScreen.fill(graphics, Math.round(step.x()), Math.round(step.y()),
                        Math.round(step.x() + step.width()), Math.round(step.y() + step.height()), step.rgb(),
                        step.alpha(), step.z());
                case IMAGE -> BtdScreen.image(graphics, BtdScreen.named(step.name()), step.u0(), step.v0(),
                        step.u1(), step.v1(), step.x(), step.y(), step.width(), step.height(), step.degrees(),
                        1.0F, 1.0F, 1.0F, step.alpha(), step.z());
                case CLOCK -> clock(graphics, step);
            }
        }
    }

    /** The last tick (from T) the sequence draws anything. */
    static float endOf(BtdLook.Sequence sequence) {
        return BtdSequenceTimeline.endOf(sequence.kind(), sequence.cinematic());
    }

    /** When the activation's reversal sound starts, in ticks from T (the nebula fall, or the white cut). */
    static float reversalSoundAt(BtdLook.Sequence sequence) {
        return BtdSequenceTimeline.reversalSoundAt(sequence.kind(), sequence.cinematic());
    }

    // The LCD clock's panel and digits (P10), sized by the font.
    private static void clock(GuiGraphics graphics, BtdSequenceTimeline.Step step) {
        String text = step.name();
        Font font = Minecraft.getInstance().font;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        float scale = Mth.clamp(height / 60.0F, 2.0F, 6.0F);
        float panelWidth = (font.width(text) + 8) * scale;
        float panelHeight = (font.lineHeight + 4) * scale;
        float x = (width - panelWidth) / 2.0F;
        float y = height * 0.16F;
        BtdScreen.fill(graphics, Math.round(x), Math.round(y), Math.round(x + panelWidth), Math.round(y + panelHeight),
                step.rgb(), 0.85F, step.z());
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + 4 * scale, y + 2.5F * scale, BtdSequenceTimeline.TEXT_Z);
        pose.scale(scale, scale, 1.0F);
        graphics.drawString(font, text, 0, 0, 0xFFFF5A4A, false);
        pose.popPose();
        graphics.flush();
    }
}
