package rotp.addons.twoh.client.overwrite.inplace;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.quick.QuickRing;
import rotp.core.api.client.hud.HotbarLine;
import rotp.core.api.client.hud.SkillFrames;
import rotp.core.api.skillbar.SelectionWheelRing.Entry;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * The strip of quick writes over the hotbar: the skill bar's cells in platinum, seven at most and none of them cut, and over
 * them the line that names the chosen one. What cannot be written on what he aims at is dim. It stands as high as the game's
 * own name of a held item would let it, and higher while the game says something over the hotbar.
 */
final class StripPainter {
    static final int MOST_CELLS = 7;
    /** From the top of the line to the top of the cells, and from the cells to where the game would name a held item. */
    private static final int LINE = 12;
    private static final int UNDER_ITEM_NAME = 13;
    private static final int OVER_MESSAGE = 2;
    private static final int APPEAR_MS = 60;
    private static final int STEP_MS = 40;
    private static final int RISE_MS = 100;

    private static int first;
    /** When the cells moved on by one, and from where: they glide over in {@link #STEP_MS}. */
    private static int from;
    private static long movedAt;
    private static float risen;
    private static long lastFrame;
    /** What cannot be written on what he aimed at when the server last said so: it does not flicker as he looks about. */
    private static final Set<ResourceLocation> REFUSED = new HashSet<>();
    @Nullable
    private static HotbarLine line;

    private StripPainter() {}

    /** Line and cells, as wide as the longest strip; where they stand while the game says nothing. */
    static HudBox box(int screenWidth, int screenHeight) {
        int width = SkillFrames.rowWidth(MOST_CELLS);
        return new HudBox((screenWidth - width) / 2, HotbarLine.overHotbarY(screenHeight) - UNDER_ITEM_NAME - LINE, width,
                LINE + SkillFrames.ROW_HEIGHT);
    }

    static int rowX(HudBox box, int cells) {
        return box.centreX() - SkillFrames.rowWidth(cells) / 2;
    }

    static int rowY(HudBox box) {
        return box.y() + LINE;
    }

    static void draw(GuiGraphics g) {
        long now = Util.getMillis();
        List<Entry> entries = QuickRing.there();
        if (!QuickStrip.isUp() || entries.isEmpty()) {
            lastFrame = 0;
            return;
        }
        boolean comesUp = lastFrame == 0;
        float passed = comesUp ? 0 : now - lastFrame;
        lastFrame = now;
        if (comesUp) {
            REFUSED.clear();
        }
        for (Entry entry : entries) {
            switch (QuickRing.state(entry)) {
                case REFUSED -> REFUSED.add(entry.id());
                case ASKING -> {}
                default -> REFUSED.remove(entry.id());
            }
        }
        ResourceLocation chosen = QuickRing.id(QuickStrip.control().chosen());
        int at = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (chosen.equals(entries.get(i).id())) {
                at = i;
            }
        }
        int cells = Math.min(entries.size(), MOST_CELLS);
        int begin = at < 0 ? Math.min(first, entries.size() - cells) : Math.clamp(at - cells / 2, 0, entries.size() - cells);
        if (comesUp) {
            from = begin;
            movedAt = 0;
        }
        else if (begin != first) {
            from = first;
            movedAt = now;
        }
        first = begin;

        HudBox box = box(g.guiWidth(), g.guiHeight());
        HudBox message = HudLayout.ref(HudRef.ACTION_BAR);
        int rise = Math.max(0, box.bottom() + OVER_MESSAGE - message.y());
        boolean said = ((GuiAccessor) Minecraft.getInstance().gui).getOverlayMessageTime() > 0;
        risen = comesUp ? said ? 1 : 0 : Math.clamp(risen + (said ? passed : -passed) / RISE_MS, 0, 1);
        box = box.moved(0, -Math.round(rise * risen));
        try (Placement place = HudLayout.place(g, InPlaceHud.STRIP, box)) {
            if (place.shown()) {
                cells(g, box, entries, begin, cells, at, Math.min(1, (float) QuickStrip.upFor() / APPEAR_MS), now);
            }
        }
        HotbarLine.hideItemName();
    }

    private static void cells(GuiGraphics g, HudBox box, List<Entry> entries, int begin, int cells, int at, float alpha,
            long now) {
        int x = rowX(box, cells);
        int y = rowY(box);
        SkillFrames.row(g, x, y, cells, SkillFrames.Material.PLATINUM, alpha);
        float left = Math.max(0, 1 - (float) (now - movedAt) / STEP_MS);
        int glide = Math.round(Math.clamp(begin - from, -1, 1) * SkillFrames.SLOT_STEP * left);
        // while they glide, the one that would reach over the row's end waits
        int firstWhole = glide < 0 ? 1 : 0;
        int pastWhole = glide > 0 ? cells - 1 : cells;
        for (int i = firstWhole; i < pastWhole; i++) {
            Entry entry = entries.get(begin + i);
            SkillFrames.icon(g, entry.icon(), x + i * SkillFrames.SLOT_STEP + glide, y,
                    entry.isLocked() || REFUSED.contains(entry.id()), alpha);
        }
        if (begin > 0) {
            SkillFrames.arrow(g, x, y, cells, true, alpha);
        }
        if (begin + cells < entries.size()) {
            SkillFrames.arrow(g, x, y, cells, false, alpha);
        }
        if (at >= 0) {
            SkillFrames.chosen(g, x + (at - begin) * SkillFrames.SLOT_STEP, y, alpha);
        }
        // the gold frame would hide half of these, in its own cell and in the one before
        for (int i = firstWhole; i < pastWhole; i++) {
            Entry entry = entries.get(begin + i);
            int cellX = x + i * SkillFrames.SLOT_STEP + glide;
            if (entry.isLocked()) {
                SkillFrames.padlock(g, cellX, y, alpha);
            }
            if (entry.timeLeft() != Entry.NO_TIME_LIMIT) {
                SkillFrames.timeLeft(g, cellX, y, entry.timeLeft(), alpha);
            }
        }
        line = at < 0 ? null : HotbarLine.of(entries.get(at), line);
        if (line != null) {
            line.draw(g, box.centreX(), box.y(), alpha);
        }
    }
}
