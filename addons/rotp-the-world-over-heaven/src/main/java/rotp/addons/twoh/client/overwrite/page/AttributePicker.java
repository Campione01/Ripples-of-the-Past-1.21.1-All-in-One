package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.overwrite.AttrText;
import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.EnchantmentChoice;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.net.AttributeEditorPayloads.AttributeRow;
import rotp.addons.twoh.client.overwrite.AttrCatalogue.View;
import rotp.core.config.client.screen.PaperKit;

/**
 * The attribute list or the Curios slot list of the attribute editor (round 36), or the enchantments of a stack, in the
 * right column while it is open: a search over names, ids and mod names, the attributes in their groups (the game's
 * categories, NeoForge, Apothic Attributes, Puffish Attributes, each other mod), each with the target's value in the
 * attribute's own format; the slots by Curios' own names and icons with the target's count; the enchantments this stack
 * takes before those a part of the Saint's Corpse opens; or the places he noted down, the newest first. A choice goes back
 * to the detail.
 */
final class AttributePicker {
    static final int ROW_H = 12;
    static final int SLOT_ROW_H = 18;
    static final int HEAD_H = 14;

    /** What it lists, with the words in its empty search field. */
    enum Choices {
        ATTRIBUTES("gui.rotp_twoh.attr.search"),
        SLOTS("gui.rotp_twoh.slots.search"),
        ENCHANTMENTS("gui.rotp_twoh.page.search.hint"),
        PLACES("gui.rotp_twoh.page.search.hint");

        private final String search;

        Choices(String search) {
            this.search = search;
        }
    }

    /** What the page gives the list: the target's catalogue, the operation, the choice now and where a choice goes. */
    interface Host {
        @Nullable
        View catalogue();

        List<EnchantmentChoice.Entry> enchantments();

        @Nullable
        OpDef op();

        String chosen();

        void choose(String key);

        void sound();

        void close();
    }

    /** One choice: an attribute (its id) or a slot kind (its Curios id). */
    record Entry(String key, ResourceLocation id, String name, String mod) {}

    /** A noted place as the server names it, whether it is the chosen one, and what taking it does. */
    record Place(Component label, boolean chosen, Runnable take) {}

    private record Line(@Nullable Component head, @Nullable Entry entry, @Nullable EnchantmentChoice.Entry enchantment,
            @Nullable Place place) {
        private Line(@Nullable Component head, @Nullable Entry entry) {
            this(head, entry, null, null);
        }
    }

    private final PageHover hover;
    private final Host host;
    private Choices shown = Choices.ATTRIBUTES;
    private boolean slots;
    /** The noted places, as they were when their list was opened. */
    private List<Place> places = List.of();
    private String query = "";
    @Nullable
    private PageField field;
    private final PaperScroll scroll = new PaperScroll();
    /** The list is built again at a new search or catalogue, and once a second for the rest: a large pack has hundreds. */
    private static final int KEEP_TICKS = 20;
    @Nullable
    private List<Line> built;
    @Nullable
    private View builtOf;
    private long builtAt;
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

    /** Opens one of the lists; the search starts empty. */
    void open(Choices choices) {
        shown = choices;
        slots = choices == Choices.SLOTS;
        query = "";
        built = null;
        if (field != null) {
            field.setValue("");
            field.setHint(Component.translatable(choices.search));
        }
        scroll.home();
    }

    /** Opens the list of the noted places, in the order given. */
    void open(List<Place> noted) {
        places = noted;
        open(Choices.PLACES);
    }

    void initFields(Font font, java.util.function.Consumer<PageField> adder) {
        field = PageField.search(font, Component.translatable("gui.rotp_twoh.attr.search"));
        field.setMaxLength(80);
        field.setHint(Component.translatable("gui.rotp_twoh.attr.search"));
        field.setValue(query);
        field.setResponder(value -> {
            if (!value.equals(query)) {
                query = value;
                built = null;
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
    private List<Line> lines() {
        View cat = catalogue();
        long now = OwState.now();
        if (built == null || builtOf != cat || now - builtAt >= KEEP_TICKS) {
            built = build(cat);
            builtOf = cat;
            builtAt = now;
        }
        return built;
    }

    @Nullable
    private View catalogue() {
        return shown == Choices.ENCHANTMENTS || shown == Choices.PLACES ? null : host.catalogue();
    }

    private List<Line> build(@Nullable View cat) {
        SearchQuery search = SearchQuery.parse(query);
        List<Line> out = new ArrayList<>();
        OpDef op = host.op();
        if (shown == Choices.ENCHANTMENTS) {
            if (op != null) {
                host.enchantments().stream()
                        .filter(e -> search.isEmpty() || search.matches(e.name().getString(), e.id().toString(),
                                AttrText.mod(e.id().getNamespace())))
                        .sorted(Comparator.comparing((EnchantmentChoice.Entry e) -> !EnchantmentChoice.open(op, e))
                                .thenComparing(e -> e.name().getString(), String.CASE_INSENSITIVE_ORDER))
                        .forEach(e -> out.add(new Line(null, null, e, null)));
            }
            return out;
        }
        if (shown == Choices.PLACES) {
            places.stream().filter(place -> search.isEmpty() || search.matches(place.label().getString(), "", ""))
                    .forEach(place -> out.add(new Line(null, null, null, place)));
            return out;
        }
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
                    "Minecraft: " + OwText.words(category));
        }
        return Component.literal(AttrText.mod(group));
    }

    /** The height of a row in the list that is open, by which it pages. */
    int rowHeight() {
        return slots ? SLOT_ROW_H : ROW_H;
    }

    private int height(Line line) {
        return line.head() != null ? HEAD_H : rowHeight();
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
        View cat = catalogue();
        OpDef op = host.op();
        int rx = l.rightX();
        int rw = l.rightW();
        int y = l.top() + 1;
        if (field != null) {
            field.visible = true;
            field.place(rx, y, rw, PaperKit.CONTROL_HEIGHT);
            field.render(g, mouseX, mouseY, partialTick);
        }
        y += 21;
        listX = rx;
        listW = rw;
        listTop = y;
        listBottom = l.bottom() - 22;
        List<Line> lines = lines();
        int content = 0;
        for (Line line : lines) {
            content += height(line);
        }
        // an empty search says nothing; a target without Curios slots, or a list not yet come, does
        Component empty = !lines.isEmpty() ? null : slots && cat != null && cat.slotIds().isEmpty()
                ? Component.translatable("gui.rotp_twoh.slots.no_curios")
                : cat == null && slots ? Component.translatable("gui.rotp_twoh.attr.wait") : null;
        if (empty != null) {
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
                else if (line.enchantment() != null) {
                    enchantment(g, line.enchantment(), op, rx, at, rowW, h,
                            inList && in(mouseX, mouseY, rx, at, rowW, h));
                }
                else if (line.place() != null) {
                    place(g, line.place(), rx, at, rowW, h, inList && in(mouseX, mouseY, rx, at, rowW, h));
                }
                else {
                    row(g, line.entry(), cat, rx, at, rowW, h, inList && in(mouseX, mouseY, rx, at, rowW, h));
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

    private void row(GuiGraphics g, Entry e, @Nullable View cat, int x, int y, int w, int h, boolean over) {
        boolean chosen = e.key().equals(host.chosen());
        PageDraw.rowBack(g, x, y, w, h, chosen, over);
        Component value;
        boolean present;
        int nameX = x + 3;
        if (slots) {
            AttrText.slotIcon(g, e.key(), x + 2, y + 1);
            nameX = x + 21;
            int count = AttrUi.slotCount(cat, e.key());
            present = count >= 0;
            value = present ? Component.translatable("gui.rotp_twoh.slots.count", count) : Component.literal("—");
        }
        else {
            AttributeRow r = AttrUi.row(cat, e.id());
            boolean known = r != null && r.current() != null;
            present = cat == null || known;
            value = known ? AttrText.value(e.id(), r.current().value()) : Component.literal(cat == null ? "" : "—");
        }
        int ty = y + (h - 8) / 2;
        PageDraw.textRight(g, value, x + w - 2, ty, present ? INK_SOFT : INK_FAINT);
        Component name = Component.literal(e.name());
        int room = x + w - 2 - PageDraw.width(value) - 4 - nameX;
        PageDraw.name(g, name, nameX, ty, room, chosen, present ? INK : INK_FAINT);
        if (over) {
            hover.named(g, x, y, w, h, name, PageDraw.width(name) > room);
        }
        choice(e.key(), x, y, w, h);
    }

    private void choice(String key, int x, int y, int w, int h) {
        click(x, y, w, h, () -> take(key));
    }

    private void take(String key) {
        take(() -> host.choose(key));
    }

    private void take(Runnable choice) {
        choice.run();
        host.sound();
        host.close();
    }

    /** Enter takes the one row his search leaves, and nothing while there are several. */
    void enter() {
        List<Line> found = lines().stream().filter(line -> line.head() == null).toList();
        if (!query.isBlank() && found.size() == 1) {
            Line one = found.getFirst();
            if (one.place() != null) {
                take(one.place().take());
            }
            else {
                take(one.enchantment() != null ? one.enchantment().id().toString() : one.entry().key());
            }
        }
    }

    /** A noted place; the day and the time stay whole however long its name is. */
    private void place(GuiGraphics g, Place place, int x, int y, int w, int h, boolean over) {
        PageDraw.rowBack(g, x, y, w, h, place.chosen(), over);
        int room = w - 5;
        // the chosen row is bold, and so wider
        ToIntFunction<Component> width = text -> PageDraw.width(place.chosen()
                ? text.copy().withStyle(ChatFormatting.BOLD) : text);
        Component line = PlaceRow.line(place.label(), room, width);
        PageDraw.name(g, line != null ? line : place.label(), x + 3, y + (h - 8) / 2, room, place.chosen(), INK);
        if (over) {
            hover.named(g, x, y, w, h, place.label(), width.applyAsInt(place.label()) > room);
        }
        click(x, y, w, h, () -> take(place.take()));
    }

    /** An enchantment with the level the stack has of it; one that a part of the Saint's Corpse opens is faint, with a lock. */
    private void enchantment(GuiGraphics g, EnchantmentChoice.Entry e, OpDef op, int x, int y, int w, int h, boolean over) {
        String key = e.id().toString();
        boolean chosen = key.equals(host.chosen());
        Component lock = EnchantmentChoice.lock(op, e);
        PageDraw.rowBack(g, x, y, w, h, chosen, over);
        int right = x + w - 2;
        int ty = y + (h - 8) / 2;
        if (lock != null) {
            right -= PageDraw.LOCK_ROOM;
            PaperKit.glyph(g, PaperKit.Glyph.LOCK, right, y + (h - 12) / 2, INK_SOFT);
        }
        else if (e.level() > 0) {
            Component level = EnchantmentChoice.level(e.level());
            PageDraw.textRight(g, level, right, ty, INK_SOFT);
            right -= PageDraw.width(level);
        }
        int room = right - 4 - x - 3;
        PageDraw.name(g, e.name(), x + 3, ty, room, chosen, lock == null ? INK : INK_FAINT);
        if (over) {
            hover.named(g, x, y, w, h, e.name(), PageDraw.width(e.name()) > room, lock);
        }
        choice(key, x, y, w, h);
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        if (scroll.pressBar(mx, my, listX + listW - PaperScroll.BAR_W, rowHeight())) {
            return true;
        }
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
            scroll.wheel(amount, rowHeight());
            return true;
        }
        return false;
    }
}
