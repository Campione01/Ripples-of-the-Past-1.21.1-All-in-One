package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetData;
import rotp.core.impl.stands.goldexperience.client.LifeformFrame;
import rotp.core.impl.stands.goldexperience.client.LifeformPointsMeter;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.impl.stands.goldexperience.client.LifeformStandHead;
import rotp.core.impl.stands.goldexperience.client.LifeformTileLook;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.SubtypeResourceLocation;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Choose Lifeform's choices on paper: in the grid view rows of 1.16 tiles, in the list view a row each, every one with the
 * creature's portrait in the frame; in the Genes tab the genes, each with its Stand's head and its copy's time. A click
 * or Enter chooses one; the screen keeps which is chosen, favourite or new, and how each stands against the life points.
 */
final class GoldExperienceChooseLifeformList extends PaperKit.PaperListBase<GoldExperienceChooseLifeformList.Entry> {
    private static final int TILE_BOX_WIDTH = GoldExperienceChooseLifeformLayout.TILE_WIDTH - 4;
    private static final int FRAME_WIDTH = GoldExperienceChooseLifeformLayout.TILE_FRAME_WIDTH;
    private static final int FRAME_HEIGHT = GoldExperienceChooseLifeformLayout.TILE_FRAME_HEIGHT;
    private static final int PORTRAIT = GoldExperienceChooseLifeformLayout.TILE_PORTRAIT;
    private static final int ROW_FRAME = GoldExperienceChooseLifeformLayout.ROW_FRAME;
    private static final int ROW_PORTRAIT = GoldExperienceChooseLifeformLayout.ROW_PORTRAIT;
    private static final int STAND_HEAD = 16;
    // "Requiem only" on a humanoid's slot, as 1.16 wrote on its tiles: light purple on the dark well
    private static final int HUMANOID_WORDS = PaperKit.ACCENT_FILL;
    private static final int LOCK_ON_WELL = 0xFFAAAAAA;

    private final GoldExperienceChooseLifeformScreen screen;
    private final boolean grid;
    private final boolean genes;
    private final int columns;
    private List<String> shownIds = List.of();

    GoldExperienceChooseLifeformList(Minecraft minecraft, GoldExperienceChooseLifeformScreen screen, int x, int y,
            int width, int height, boolean grid, boolean genes) {
        super(minecraft, x, y, width, height, !grid ? GoldExperienceChooseLifeformLayout.LIST_ROW
                : genes ? GoldExperienceChooseLifeformLayout.GENE_TILE_HEIGHT : GoldExperienceChooseLifeformLayout.TILE_HEIGHT);
        this.screen = screen;
        this.grid = grid;
        this.genes = genes;
        this.columns = grid ? GoldExperienceChooseLifeformLayout.columns(getRowWidth()) : 1;
    }

    boolean genes() {
        return genes;
    }

    /** Shows these kinds; the one the keyboard is on stays focused if it is still among them. */
    void show(List<EntitySubtype<?>> choices) {
        fill(choices.stream().map(Cell::new).toList());
    }

    /** Shows these genes, as {@link #show} does kinds. */
    void showGenes(List<LifeformBudgetData.Gene> library) {
        fill(library.stream().map(Cell::new).toList());
    }

    private void fill(List<Cell> cells) {
        List<String> ids = cells.stream().map(cell -> cell.id).toList();
        if (ids.equals(shownIds)) {
            // the same choices: the cells stay (focus, hover), a gene takes its latest numbers and detail
            Map<String, LifeformBudgetData.Gene> fresh = new HashMap<>();
            cells.forEach(cell -> {
                if (cell.gene != null) {
                    fresh.put(cell.id, cell.gene);
                }
            });
            for (Entry entry : children()) {
                for (Cell cell : entry.cells) {
                    if (cell.gene != null && fresh.containsKey(cell.id)) {
                        cell.gene = fresh.get(cell.id);
                    }
                }
            }
            return;
        }
        shownIds = ids;
        String focusedId = focusedId();
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < cells.size(); i += columns) {
            entries.add(new Entry(cells.subList(i, Math.min(i + columns, cells.size()))));
        }
        replaceEntries(entries);
        if (focusedId != null) {
            focus(focusedId, false);
        }
        // only when rows went: setting the scroll stops a glide the wheel started
        if (getScrollAmount() > getMaxScroll()) {
            setScrollAmount(getMaxScroll());
        }
    }

    @Nullable
    private String focusedId() {
        Entry entry = getFocused();
        return entry != null && entry.getFocused() instanceof Cell cell ? cell.id : null;
    }

    /** Puts the keyboard on this choice, and with {@code scroll} brings its row into view. */
    void focus(String id, boolean scroll) {
        for (Entry entry : children()) {
            for (Cell cell : entry.cells) {
                if (cell.id.equals(id)) {
                    entry.setFocused(cell);
                    setFocused(entry);
                    if (scroll) {
                        ensureVisible(entry);
                    }
                    return;
                }
            }
        }
    }

    /** Brings the row of this choice into view without moving the keyboard. */
    void reveal(String id) {
        for (Entry entry : children()) {
            if (entry.cells.stream().anyMatch(cell -> cell.id.equals(id))) {
                ensureVisible(entry);
                return;
            }
        }
    }

    /** The choice under the pointer, if it is over one. */
    @Nullable
    Cell cellAt(double mouseX, double mouseY) {
        if (!isMouseOver(mouseX, mouseY)) {
            return null;
        }
        // from the position itself: a click can come before the frame that would note the pointer over this row
        Entry entry = getEntryAtPosition(mouseX, mouseY);
        if (entry == null) {
            return null;
        }
        for (Cell cell : entry.cells) {
            if (cell.isMouseOver(mouseX, mouseY)) {
                return cell;
            }
        }
        return null;
    }

    /** The choice the keyboard is on, if any. */
    @Nullable
    Cell focusedCell() {
        Entry entry = getFocused();
        return entry != null && entry.getFocused() instanceof Cell cell ? cell : null;
    }

    final class Entry extends ContainerObjectSelectionList.Entry<Entry> {
        private final List<Cell> cells;

        private Entry(List<Cell> cells) {
            this.cells = List.copyOf(cells);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                int mouseX, int mouseY, boolean hovering, float partialTick) {
            Font font = screen.font();
            if (!grid) {
                Cell cell = cells.get(0);
                cell.setRectangle(width + 4, GoldExperienceChooseLifeformLayout.LIST_ROW - 2, left - 2, top - 2);
                renderRow(graphics, font, cell, top, left, width, hovering && cell.isMouseOver(mouseX, mouseY));
                return;
            }
            int tileHeight = (genes ? GoldExperienceChooseLifeformLayout.GENE_TILE_HEIGHT
                    : GoldExperienceChooseLifeformLayout.TILE_HEIGHT) - 4;
            int offset = Math.max(0, (width - columns * GoldExperienceChooseLifeformLayout.TILE_WIDTH) / 2);
            for (int i = 0; i < cells.size(); i++) {
                Cell cell = cells.get(i);
                int tileX = left + offset + i * GoldExperienceChooseLifeformLayout.TILE_WIDTH + 2;
                cell.setRectangle(TILE_BOX_WIDTH, tileHeight, tileX, top);
                renderTile(graphics, font, cell, tileX, top, hovering && cell.isMouseOver(mouseX, mouseY));
            }
        }

        private void renderTile(GuiGraphics graphics, Font font, Cell cell, int x, int top, boolean hovered) {
            LifeformTileLook look = screen.look(cell, hovered || cell.isFocused());
            int frameX = x + (TILE_BOX_WIDTH - FRAME_WIDTH) / 2;
            int rim = LifeformFrame.RIM;
            LifeformFrame.frame(graphics, frameX, top, FRAME_WIDTH, FRAME_HEIGHT, look.frameNew());
            boolean withStand = cell.gene != null && cell.gene.standId() != null;
            // with a Stand the creature stands at the left, the Stand's head at the top right
            int portraitX = withStand ? frameX + rim + 1 : frameX + (FRAME_WIDTH - PORTRAIT) / 2;
            int portraitY = top + (FRAME_HEIGHT - PORTRAIT) / 2;
            portrait(graphics, cell, portraitX, portraitY, PORTRAIT);
            if (withStand) {
                // in front of the creature, which the inventory drawing puts in front of the page
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 200);
                LifeformStandHead.render(graphics, cell.gene.standId(), frameX + FRAME_WIDTH - rim - STAND_HEAD, top + rim,
                        STAND_HEAD);
                graphics.pose().popPose();
            }
            if (look.faded()) {
                LifeformFrame.fade(graphics, frameX, top, FRAME_WIDTH, FRAME_HEIGHT, look.frameNew(), frameX, top,
                        frameX + FRAME_WIDTH, top + FRAME_HEIGHT);
            }
            LifeformFrame.rings(graphics, frameX, top, FRAME_WIDTH, FRAME_HEIGHT, look.chosenRing(), look.cursorRing());
            if (look.humanoidWords()) {
                humanoidWords(graphics, font, frameX, top);
            }
            else if (look.count() != null) {
                LifeformFrame.count(graphics, font, look.count(), frameX, top, FRAME_WIDTH, FRAME_HEIGHT, look.countColor());
            }
            if (look.lock()) {
                LifeformFrame.lock(graphics, frameX, top, FRAME_HEIGHT, LOCK_ON_WELL);
            }
            if (cell.gene == null && screen.isFavorite(cell.id)) {
                LifeformFrame.favorite(graphics, frameX, top, FRAME_WIDTH);
            }
            int nameY = top + GoldExperienceChooseLifeformLayout.TILE_NAME_Y;
            String name = PaperKit.oneLine(font, cell.name().getString(), TILE_BOX_WIDTH - 2);
            PaperKit.text(graphics, font, Component.literal(name), x + (TILE_BOX_WIDTH - font.width(name)) / 2, nameY,
                    look.nameColor());
            if (cell.gene != null) {
                Component time = GoldExperienceChooseLifeformScreen.timeLimit(cell.gene);
                PaperKit.text(graphics, font, time, x + (TILE_BOX_WIDTH - font.width(time)) / 2, nameY + 10, PaperKit.INK_SOFT);
            }
        }

        // two lines of "Requiem only" in the well, each shrunk to the well's width if a language makes it longer
        private void humanoidWords(GuiGraphics graphics, Font font, int frameX, int top) {
            int room = FRAME_WIDTH - 2 * LifeformFrame.RIM;
            Component[] lines = {Component.translatable(LifeformPointsMeter.TEXT + "humanoid.line1"),
                    Component.translatable(LifeformPointsMeter.TEXT + "humanoid.line2")};
            graphics.pose().pushPose();
            // over the faded portrait and under a tooltip, as the count
            graphics.pose().translate(0, 0, LifeformFrame.OVERLAY_Z);
            for (int i = 0; i < lines.length; i++) {
                int width = font.width(lines[i]);
                float scale = LifeformTileLook.scaleToFit(width, room);
                float lineX = frameX + FRAME_WIDTH / 2F - width * scale / 2F;
                float lineY = top + FRAME_HEIGHT / 2F - 9 + i * 10;
                graphics.pose().pushPose();
                graphics.pose().translate(lineX, lineY, 0);
                graphics.pose().scale(scale, scale, 1);
                graphics.drawString(font, lines[i], 0, 0, HUMANOID_WORDS, true);
                graphics.pose().popPose();
            }
            graphics.pose().popPose();
        }

        private void renderRow(GuiGraphics graphics, Font font, Cell cell, int top, int left, int width, boolean hovered) {
            LifeformTileLook look = screen.look(cell, false);
            int rowTop = top - 2;
            int rowBottom = top + GoldExperienceChooseLifeformLayout.LIST_ROW - 4;
            if (hovered) {
                graphics.fill(left - 2, rowTop, left + width + 2, rowBottom, PaperKit.HOVER);
            }
            int frameX = left;
            LifeformFrame.frame(graphics, frameX, rowTop, ROW_FRAME, ROW_FRAME, look.frameNew());
            int portraitX = frameX + (ROW_FRAME - ROW_PORTRAIT) / 2;
            int portraitY = rowTop + (ROW_FRAME - ROW_PORTRAIT) / 2;
            portrait(graphics, cell, portraitX, portraitY, ROW_PORTRAIT);
            if (look.faded()) {
                LifeformFrame.fade(graphics, frameX, rowTop, ROW_FRAME, ROW_FRAME, look.frameNew(), portraitX, portraitY,
                        portraitX + ROW_PORTRAIT, portraitY + ROW_PORTRAIT);
            }
            LifeformFrame.rings(graphics, frameX, rowTop, ROW_FRAME, ROW_FRAME, look.chosenRing(), false);

            int right = left + width - 3;
            if (look.chosenRing()) {
                PaperKit.glyph(graphics, PaperKit.Glyph.CHECK, right - 9, top + 6, PaperKit.ACCENT);
                right -= 13;
            }
            // "12 points" in the fit's colour, a lock before it when out of reach; a humanoid's "Requiem only · 3 points"
            int pointsColor = screen.rowPointsColor(cell);
            MutableComponent points = screen.rowPoints(cell);
            if (points != null) {
                int pointsWidth = font.width(points);
                PaperKit.text(graphics, font, points, right - pointsWidth, top + 6, pointsColor);
                right -= pointsWidth + 2;
            }
            if (look.faded()) {
                PaperKit.glyph(graphics, PaperKit.Glyph.LOCK, right - 9, top + 5, pointsColor);
                right -= 11;
            }
            right -= 2;
            if (cell.gene == null && screen.isFavorite(cell.id)) {
                RenderSystem.enableBlend();
                graphics.blitSprite(LifeformFrame.FAVORITE, right - LifeformFrame.FAVORITE_SIZE, top + 5,
                        LifeformFrame.FAVORITE_SIZE, LifeformFrame.FAVORITE_SIZE);
                right -= LifeformFrame.FAVORITE_SIZE + 4;
            }
            int textX = left + ROW_FRAME + 5;
            int room = right - textX - 2;
            String name = PaperKit.oneLine(font, cell.name().getString(), room);
            PaperKit.text(graphics, font, Component.literal(name), textX, top + 2, look.nameColor());
            if (cell.gene != null) {
                renderGeneLine(graphics, font, cell.gene, textX, top + 12, room);
            }
            else {
                // the kind's mod by its name; the id stays searchable but is not shown
                String mod = PaperKit.oneLine(font, SearchQuery.modName(SearchQuery.namespace(cell.id)), room);
                PaperKit.text(graphics, font, Component.literal(mod), textX, top + 12, PaperKit.INK_FAINT);
            }
            if (cell.isFocused()) {
                graphics.renderOutline(left - 2, rowTop, width + 4, rowBottom - rowTop, PaperKit.INK);
            }
        }

        // a gene's second line: its copy's time, then its Stand's head and name
        private void renderGeneLine(GuiGraphics graphics, Font font, LifeformBudgetData.Gene gene, int x, int y, int room) {
            Component time = GoldExperienceChooseLifeformScreen.timeLimit(gene);
            PaperKit.text(graphics, font, time, x, y, PaperKit.INK_SOFT);
            int standX = x + font.width(time) + 6;
            if (gene.standId() != null && room - (standX - x) > 30) {
                LifeformStandHead.render(graphics, gene.standId(), standX, y - 1, LifeformStandHead.LINE_SIZE);
                String stand = PaperKit.oneLine(font, LifeformStandHead.name(gene.standId()).getString(), room - (standX - x) - LifeformStandHead.LINE_NAME_X);
                PaperKit.text(graphics, font, Component.literal(stand), standX + LifeformStandHead.LINE_NAME_X, y, PaperKit.INK_SOFT);
            }
        }

        private void portrait(GuiGraphics graphics, Cell cell, int x, int y, int size) {
            if (cell.choice != null) {
                LifeformPortrait.render(graphics, cell.choice, x, y, size);
            }
            else {
                EntitySubtype<?> kind = cell.kind();
                if (kind != null) {
                    LifeformPortrait.render(graphics, kind, x, y, size);
                }
                else {
                    LifeformPortrait.render(graphics, null, null, x, y, size, false, 1.0F);
                }
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return cells;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return cells;
        }
    }

    /** One choice, a kind or a gene: it only takes the click, the keys and the focus; its row or tile draws it. */
    final class Cell extends AbstractButton {
        @Nullable final EntitySubtype<?> choice;
        @Nullable LifeformBudgetData.Gene gene;
        final String id;

        private Cell(EntitySubtype<?> choice) {
            super(0, 0, 10, 10, choice.getDescription());
            this.choice = choice;
            this.gene = null;
            this.id = choice.getId().toString();
        }

        private Cell(LifeformBudgetData.Gene gene) {
            super(0, 0, 10, 10, GoldExperienceChooseLifeformScreen.geneName(gene));
            this.choice = null;
            this.gene = gene;
            this.id = gene.id();
        }

        Component name() {
            return getMessage();
        }

        /** The kind a gene is of, when this game has it. */
        @Nullable
        EntitySubtype<?> kind() {
            if (choice != null) {
                return choice;
            }
            try {
                return EntitySubtype.getSubtype(new SubtypeResourceLocation(gene.kindId()));
            }
            catch (RuntimeException notAnId) {
                return null;
            }
        }

        @Override
        public void onPress() {
            screen.choose(this);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
