package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.overwrite.AttrText;
import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.net.AttributeEditorPayloads.AttributeRow;
import rotp.addons.twoh.client.overwrite.AttrCatalogue.View;
import rotp.core.config.client.screen.PaperKit;

/**
 * The attribute list or the Curios slot list of the attribute editor (round 36), in the right column while it is open:
 * a search over names, ids and mod names, the attributes in their groups (the game's categories, NeoForge, Apothic
 * Attributes, Puffish Attributes, each other mod), each with the target's value in the attribute's own format; the
 * slots by Curios' own names and icons with the target's count. A choice goes back to the detail.
 */
final class AttributePicker {
    static final int ROW_H = 12;
    static final int SLOT_ROW_H = 18;
    static final int HEAD_H = 14;

    /** What the page gives the list: the target's catalogue, the operation, the choice now and where a choice goes. */
    interface Host {
        @Nullable
        View catalogue();

        @Nullable
        OpDef op();

        String chosen();

        void choose(String key);

        void sound();

        void close();
    }

    /** One choice: an attribute (its id) or a slot kind (its Curios id). */
    record Entry(String key, ResourceLocation id, String name, String mod) {}

    private record Line(@Nullable Component head, @Nullable Entry entry) {}

    private final PageHover hover;
    private final Host host;
    private boolean slots;
    private String query = "";
    @Nullable
    private PaperKit.Field field;
    private final PaperScroll scroll = new PaperScroll();
    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    private int listX;
    private int listW;
    private int listTop;
    private int listBottom;

    AttributePicker(PageHover hover, Host host) {
        this.hover = hover;
        this.host = host;
    }

    /** Opens the attribute list, or with {@code slots} the Curios slot list; the search starts empty. */
    void open(boolean slots) {
        this.slots = slots;
        query = "";
        if (field != null) {
            field.setValue("");
            field.setHint(Component.translatable(slots ? "gui.rotp_twoh.slots.search" : "gui.rotp_twoh.attr.search")
                    .withColor(INK_FAINT & 0xFFFFFF));
        }
        scroll.home();
    }

    void initFields(Font font, java.util.function.Consumer<PaperKit.Field> adder) {
        field = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.attr.search"));
        field.setMaxLength(80);
        field.setHint(Component.translatable("gui.rotp_twoh.attr.search").withColor(INK_FAINT & 0xFFFFFF));
        field.setValue(query);
        field.setResponder(value -> {
            if (!value.equals(query)) {
                query = value;
                scroll.home();
            }
        });
        adder.accept(field);
    }

    void hideFields() {
        if (field != null) {
            field.visible = false;
        }
    }

    PaperScroll list() {
        return scroll;
    }

    // ---------------------------------------------------------------------------------------------- the list
    private List<Line> lines(@Nullable View cat) {
        SearchQuery search = SearchQuery.parse(query);
        List<Line> out = new ArrayList<>();
        if (slots) {
            List<Entry> entries = new ArrayList<>();
            if (cat != null) {
                for (String id : cat.slotIds()) {
                    Entry e = new Entry(id, ResourceLocation.fromNamespaceAndPath("curios", id),
                            AttrText.slotName(id).getString(), "Curios");
                    if (search.isEmpty() || search.matches(e.name(), id, e.mod())) {
                        entries.add(e);
                    }
                }
            }
            for (AttrUi.Section<Entry> s : AttrUi.sections(entries, Entry::id, Entry::name, ns -> ns)) {
                s.rows().forEach(e -> out.add(new Line(null, e)));
            }
            return out;
        }
        List<Entry> entries = new ArrayList<>();
        for (ResourceLocation id : AttrUi.attributes(OwState.defs().ops())) {
            Entry e = new Entry(id.toString(), id, AttrText.name(id).getString(), AttrText.mod(id.getNamespace()));
            if (search.isEmpty() || search.matches(e.name(), e.key(), e.mod())) {
                entries.add(e);
            }
        }
        for (AttrUi.Section<Entry> s : AttrUi.sections(entries, Entry::id, Entry::name, AttrText::mod)) {
            out.add(new Line(groupName(s.group()), null));
            s.rows().forEach(e -> out.add(new Line(null, e)));
        }
        return out;
    }

    static Component groupName(String group) {
        if (group.startsWith("minecraft:")) {
            String category = group.substring("minecraft:".length());
            return Component.translatableWithFallback("gui.rotp_twoh.attr.group.minecraft." + category,
                    "Minecraft: " + category);
        }
        return Component.literal(AttrText.mod(group));
    }

    private int height(Line line) {
        return line.head() != null ? HEAD_H : slots ? SLOT_ROW_H : ROW_H;
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        boxes.add(new int[] {x, y, w, h});
        clicks.add(action);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    /** Draws the list in the right column. */
    void render(GuiGraphics g, PageLayout l, int mouseX, int mouseY, float partialTick) {
        boxes.clear();
        clicks.clear();
        View cat = host.catalogue();
        OpDef op = host.op();
        int rx = l.rightX();
        int rw = l.rightW();
        int y = l.top() + 1;
        PageDraw.bold(g, Component.translatable(slots ? "gui.rotp_twoh.slots.title" : "gui.rotp_twoh.attr.title"), rx,
                y + 4, rw, INK);
        y += 18;
        if (field != null) {
            field.visible = true;
            field.place(rx, y, rw - 20, PaperKit.CONTROL_HEIGHT);
            field.render(g, mouseX, mouseY, partialTick);
        }
        boolean canClear = !query.isEmpty();
        boolean overClear = canClear && in(mouseX, mouseY, rx + rw - 18, y, 18, 18);
        PageDraw.button(g, Component.empty(), rx + rw - 18, y, 18, 18, canClear, overClear, null);
        PageDraw.cross(g, rx + rw - 13, y + 5, overClear);
        if (canClear) {
            click(rx + rw - 18, y, 18, 18, () -> {
                if (field != null) {
                    field.setValue("");
                }
            });
        }
        y += 21;
        listX = rx;
        listW = rw;
        listTop = y;
        listBottom = l.bottom() - 22;
        List<Line> lines = lines(cat);
        int content = 0;
        for (Line line : lines) {
            content += height(line);
        }
        if (lines.isEmpty()) {
            Component empty = slots && cat != null && cat.slotIds().isEmpty()
                    ? Component.translatable("gui.rotp_twoh.slots.no_curios")
                    : cat == null && slots ? Component.translatable("gui.rotp_twoh.attr.wait")
                    : Component.translatable("gui.rotp_twoh.attr.none");
            PageDraw.wrap(g, empty, rx, y + 4, rw, INK_SOFT, listBottom);
        }
        int rowW = rw - PaperScroll.BAR_W - 3;
        boolean inList = mouseY >= listTop && mouseY < listBottom;
        g.enableScissor(rx - PageDraw.POINTER_ROOM, listTop, rx + rw, listBottom);
        int at = listTop - scroll.offset();
        for (Line line : lines) {
            int h = height(line);
            if (at + h > listTop && at < listBottom) {
                if (line.head() != null) {
                    PageDraw.bold(g, line.head(), rx, at + 3, rowW, INK_SOFT);
                    g.fill(rx, at + HEAD_H - 2, rx + rowW, at + HEAD_H - 1, LINE_SOFT);
                }
                else {
                    row(g, line.entry(), cat, op, rx, at, rowW, h, inList && in(mouseX, mouseY, rx, at, rowW, h));
                }
            }
            at += h;
        }
        g.disableScissor();
        scroll.layout(listTop, listBottom - listTop, Math.max(1, content));
        PageDraw.scrollbar(g, scroll, rx + rw - PaperScroll.BAR_W, listTop, listBottom, false);
        Component back = Component.translatable("gui.rotp_twoh.form.back");
        int bw = Math.max(44, PageDraw.buttonWidth(back, false));
        int by = l.bottom() - 18;
        PageDraw.button(g, back, rx, by, bw, 18, true, in(mouseX, mouseY, rx, by, bw, 18), null);
        click(rx, by, bw, 18, host::close);
    }

    private void row(GuiGraphics g, Entry e, @Nullable View cat, @Nullable OpDef op, int x, int y, int w, int h,
            boolean over) {
        boolean chosen = e.key().equals(host.chosen());
        PageDraw.rowBack(g, x, y, w, h, chosen, over);
        Component value;
        boolean present;
        List<Component> note = new ArrayList<>();
        note.add(Component.literal(e.key() + " · " + e.mod()));
        int nameX = x + 3;
        if (slots) {
            AttrText.slotIcon(g, e.key(), x + 2, y + 1);
            nameX = x + 21;
            int count = AttrUi.slotCount(cat, e.key());
            present = count >= 0;
            value = present ? Component.translatable("gui.rotp_twoh.slots.count", count) : Component.literal("—");
            note.add(present ? Component.translatable("gui.rotp_twoh.attr.now", value)
                    : Component.translatable("gui.rotp_twoh.slots.absent"));
        }
        else {
            AttributeRow r = AttrUi.row(cat, e.id());
            present = cat == null || r != null && r.current() != null;
            if (r != null && r.current() != null) {
                value = AttrText.value(e.id(), r.current().value());
                note.add(Component.translatable("gui.rotp_twoh.attr.now", value));
                if (!r.toggle()) {
                    boolean percent = op != null && AttrUi.percent(op);
                    note.add(Component.translatable("gui.rotp_twoh.attr.allowed", percent
                            ? AttrText.percentRange(r.percent().min(), r.percent().max())
                            : AttrText.range(e.id(), r.current().absolute().min(), r.current().absolute().max())));
                }
            }
            else {
                value = Component.literal(cat == null ? "" : "—");
                if (cat != null) {
                    note.add(Component.translatable("gui.rotp_twoh.attr.absent"));
                }
            }
            if (r != null && r.contextual()) {
                note.add(Component.translatable("gui.rotp_twoh.attr.contextual"));
            }
        }
        int ty = y + (h - 8) / 2;
        int vw = PageDraw.width(value);
        PageDraw.textRight(g, value, x + w - 2, ty, present ? INK_SOFT : INK_FAINT);
        PageDraw.name(g, Component.literal(e.name()), nameX, ty, x + w - 2 - vw - 4 - nameX, chosen,
                present ? INK : INK_FAINT);
        if (over) {
            hover.zone(g, x, y, w, h, note);
        }
        click(x, y, w, h, () -> {
            host.choose(e.key());
            host.sound();
            host.close();
        });
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            boolean listed = b[1] + b[3] <= listTop || b[1] >= listBottom || my >= listTop && my < listBottom;
            if (in(mx, my, b[0], b[1], b[2], b[3]) && listed) {
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    boolean scroll(double mx, double my, double amount) {
        if (in(mx, my, listX, listTop, listW, listBottom - listTop)) {
            scroll.wheel(amount, slots ? SLOT_ROW_H : ROW_H);
            return true;
        }
        return false;
    }
}
