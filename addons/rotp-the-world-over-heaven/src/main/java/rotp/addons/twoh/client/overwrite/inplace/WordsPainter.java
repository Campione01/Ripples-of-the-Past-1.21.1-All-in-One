package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.inplace.LinesLook.Strength;
import rotp.addons.twoh.client.overwrite.inplace.WordsLayout.Tone;
import rotp.core.client.ui.utils.GuiSprites;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.FastColor.ARGB32;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * Draws the words of a {@link WordsLayout} as they come up, are chosen, struck out, written and taken back, by
 * {@link LinesLook}. The text is the game's own with its shadow, which pales less than the words; nothing lies behind it,
 * unless the player has asked the game for a ground behind every text.
 */
final class WordsPainter {
    /** Below this the game's font draws text as if it were opaque. */
    private static final int LEAST_ALPHA = 4;
    private static final int GROUND_MARGIN = 2;
    /** The game's own distance from a shadow to its letters. */
    private static final float OVER_SHADOW = 0.03F;
    /** And from the letters to the line that strikes them out, and to its shadow. */
    private static final float OVER_LETTERS = 0.01F;

    private record Ink(FormattedCharSequence words, Tone tone, float x, int y, float width, int letters) {}

    /** {@code goal}: how strong it is once it has come up. */
    private record Line(String id, Strength goal, List<Ink> inks) {}

    /** Words that have just been written, or taken back. */
    private record Writing(long since, boolean undone) {}

    private List<Line> lines = List.of();
    private final Map<String, Strength> strength = new HashMap<>();
    private final Map<String, Writing> writing = new HashMap<>();
    /** When a press on a line was turned down. */
    private final Map<String, Long> refused = new HashMap<>();
    private float shown;
    private float seen = 1;
    private long lastFrame;

    /** What is drawn from now on. A row that was there keeps the strength it had. */
    void set(WordsLayout layout) {
        List<Line> now = new ArrayList<>();
        for (WordsLayout.Row row : layout.rows()) {
            List<Ink> inks = new ArrayList<>();
            for (WordsLayout.Run run : row.runs()) {
                inks.add(new Ink(run.words().getVisualOrderText(), run.tone(), run.x(), run.y(), run.width(),
                        run.words().getString().length()));
            }
            now.add(new Line(row.id(), row.strength(), List.copyOf(inks)));
        }
        lines = List.copyOf(now);
        strength.keySet().removeIf(id -> now.stream().noneMatch(line -> line.id().equals(id)));
    }

    /** The words of this line have just come true, or with {@code undone} have gone back to what they were. */
    void written(String line, boolean undone, long nowMs) {
        writing.put(line, new Writing(nowMs, undone));
    }

    /** A press on this row did nothing: the reason comes up beside it, or the price that is too high blinks. */
    void refused(String row, long nowMs) {
        refused.put(row, nowMs);
    }

    /** They come up again, somewhere else. */
    void appearAgain() {
        shown = 0;
    }

    /** Whether something is left to see once they fade. */
    boolean visible() {
        return shown > 0;
    }

    /**
     * Draws them with their upper left corner at the pose's origin.
     *
     * @param blind  they take nothing now, since the target is not to be seen
     * @param stay   false once they fold away: they fade then
     * @param nowMs  any clock in milliseconds that runs on while time is stopped
     */
    void draw(GuiGraphics g, boolean blind, boolean stay, long nowMs) {
        float passed = lastFrame == 0 ? 0 : nowMs - lastFrame;
        lastFrame = nowMs;
        shown = toward(shown, stay ? 1 : 0, passed / LinesLook.APPEAR_MS);
        seen = toward(seen, blind ? LinesLook.UNSEEN / 255F : 1, passed / LinesLook.APPEAR_MS);
        Minecraft minecraft = Minecraft.getInstance();
        boolean still = minecraft.options.screenEffectScale().get() == 0;
        int ground = minecraft.options.getBackgroundColor(0.0F);
        for (Line line : lines) {
            Strength is = toward(strength.getOrDefault(line.id(), line.goal()), line.goal(), passed / LinesLook.CHOOSE_MS);
            strength.put(line.id(), is);
            int shadow = Math.round(is.shadow() * shown * seen);
            Writing now = still ? null : writing.get(line.id());
            Long turnedDown = refused.get(line.id());
            long since = turnedDown == null ? Long.MAX_VALUE : nowMs - turnedDown;
            int letters = 0;
            for (Ink ink : line.inks()) {
                float opacity = opacity(ink.tone(), is.letters());
                int alpha = Math.round(switch (ink.tone()) {
                    case SHORT -> opacity * LinesLook.blink(since);
                    case WHY -> Mth.lerp(Math.min(1, (float) since / LinesLook.REFUSED_MS), LinesLook.REFUSED, opacity);
                    default -> opacity;
                } * shown * seen);
                if (alpha >= LEAST_ALPHA) {
                    if (ground != 0) {
                        g.fill((int) ink.x() - GROUND_MARGIN, ink.y() - GROUND_MARGIN,
                                (int) (ink.x() + ink.width()) + GROUND_MARGIN, ink.y() + minecraft.font.lineHeight,
                                ARGB32.multiply(ground, ARGB32.color(alpha, 0xFFFFFF)));
                    }
                    ink(g, minecraft.font, ink, alpha, shadow, now, line, letters, nowMs);
                }
                letters += ink.letters();
            }
        }
        writing.values().removeIf(w -> nowMs - w.since() > (w.undone() ? LinesLook.UNDO_MS
                : LinesLook.WRITE_MS + LinesLook.SETTLE_MS));
        refused.values().removeIf(at -> nowMs - at > Math.max(LinesLook.REFUSED_MS, LinesLook.BLINKS * LinesLook.BLINK_MS));
    }

    private static void ink(GuiGraphics g, Font font, Ink ink, int alpha, int shadow, @Nullable Writing now, Line line,
            int lettersBefore, long nowMs) {
        float x = ink.x();
        if (ink.tone().price()) {
            GuiSprites.draw(g.pose(), LinesLook.SOUL_SPRITE, x, ink.y() - 1, LinesLook.SOUL_SIZE, LinesLook.SOUL_SIZE,
                    ARGB32.color(alpha, 0xFFFFFF));
            x += LinesLook.SOUL;
        }
        FormattedCharSequence words = ink.words();
        int colour = colour(ink.tone());
        if (now != null && now.undone() && ink.tone() == Tone.TRUE) {
            float back = Math.min(1, (float) (nowMs - now.since()) / LinesLook.UNDO_MS);
            colour = ARGB32.lerp(back, LinesLook.WRITTEN, colour) & 0xFFFFFF;
        }
        else if (now != null && !now.undone() && ink.tone() == Tone.WRITTEN) {
            int all = line.inks().stream().filter(each -> each.tone() == Tone.WRITTEN).mapToInt(Ink::letters).sum();
            words = beingWritten(words, lettersBefore, (float) LinesLook.WRITE_MS / all, nowMs - now.since());
        }
        if (ink.tone() == Tone.SHORT) {
            g.drawString(font, words, x, ink.y(), ARGB32.color(alpha, colour), true);
            return;
        }
        int under = ARGB32.color(shadow, colour);
        shadow(g, font, words, x, ink.y(), under);
        g.pose().pushPose();
        g.pose().translate(0, 0, OVER_SHADOW);
        g.drawString(font, words, x, ink.y(), ARGB32.color(alpha, colour), false);
        if (ink.tone() == Tone.FORMER) {
            strike(g, x + LinesLook.STRIKE_SHADOW, ink.y() + LinesLook.STRIKE_SHADOW, ink.width(), CorpsePower.shadow(under));
            strike(g, x, ink.y(), ink.width(), ARGB32.color(alpha, colour));
        }
        g.pose().popPose();
    }

    /**
     * One line through all of the words, or the shadow of that line. The game's own is a piece for each letter, each a little
     * over the one before it: in pale words these joints show.
     */
    private static void strike(GuiGraphics g, float x, float y, float width, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y + LinesLook.STRIKE_Y, OVER_LETTERS);
        g.pose().scale(width, LinesLook.STRIKE_HEIGHT, 1);
        g.fill(0, 0, 1, 1, colour);
        g.pose().popPose();
    }

    /**
     * The shadow the game's font gives these letters, and nothing but that: a quarter of each letter's own colour.
     *
     * @param colour of the letters (ARGB), as opaque as the shadow is to be
     */
    private static void shadow(GuiGraphics g, Font font, FormattedCharSequence words, float x, float y, int colour) {
        Font.StringRenderOutput out = font.new StringRenderOutput(g.bufferSource(), x, y, colour, true,
                g.pose().last().pose(), Font.DisplayMode.NORMAL, LightTexture.FULL_BRIGHT);
        words.accept(out);
        out.finish(0, x);
    }

    /**
     * A light runs over the words from the first letter to the last and leaves them written.
     *
     * @param lettersBefore how many letters of the same words stand before these
     * @param letterMs      for how long it is on each
     * @param passedMs      since it began
     */
    private static FormattedCharSequence beingWritten(FormattedCharSequence words, int lettersBefore, float letterMs,
            long passedMs) {
        return sink -> {
            int[] letter = {lettersBefore};
            return words.accept((index, style, codePoint) -> {
                float since = passedMs - letterMs * letter[0]++;
                int colour = since < 0 ? LinesLook.UNWRITTEN : since < letterMs ? LinesLook.WRITING
                        : ARGB32.lerp(Math.min(1, (since - letterMs) / LinesLook.SETTLE_MS), LinesLook.JUST_WRITTEN,
                                LinesLook.WRITTEN);
                return sink.accept(index, style.withColor(colour & 0xFFFFFF), codePoint);
            });
        };
    }

    /** How strong words of this tone are in a row whose letters are this strong. */
    private static float opacity(Tone tone, float row) {
        return switch (tone) {
            case TRUE, WOULD, WRITTEN -> row;
            case FORMER -> Mth.clampedMap(row, LinesLook.NOT_CHOSEN.letters(), LinesLook.RESTING.letters(),
                    LinesLook.FORMER_NOT_CHOSEN, LinesLook.FORMER);
            case WHY -> LinesLook.WHY;
            case SOULS, SHORT -> LinesLook.CHOSEN.letters();
        };
    }

    private static int colour(Tone tone) {
        return switch (tone) {
            case WOULD -> LinesLook.WOULD;
            case WRITTEN -> LinesLook.WRITTEN;
            case SOULS -> LinesLook.SOULS;
            case SHORT -> LinesLook.SHORT;
            case TRUE, FORMER, WHY -> LinesLook.TRUE;
        };
    }

    /** By this share of the way from a row that is not chosen to the chosen one. */
    private static Strength toward(Strength is, Strength goal, float share) {
        return new Strength(
                toward(is.letters(), goal.letters(), share * (LinesLook.CHOSEN.letters() - LinesLook.NOT_CHOSEN.letters())),
                toward(is.shadow(), goal.shadow(), share * (LinesLook.CHOSEN.shadow() - LinesLook.NOT_CHOSEN.shadow())));
    }

    private static float toward(float is, float goal, float by) {
        return is < goal ? Math.min(goal, is + by) : Math.max(goal, is - by);
    }
}
