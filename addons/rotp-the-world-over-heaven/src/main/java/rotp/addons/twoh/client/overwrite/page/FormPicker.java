package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.FormDraft.BLOCKS;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.line.LineControl.Choice;
import rotp.addons.twoh.client.overwrite.line.LineControl.Option;
import rotp.addons.twoh.client.overwrite.line.LineControl.Typed;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.page.FormDraft.Entry;
import rotp.addons.twoh.client.overwrite.portal.WalkingPortalRenderer;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The form picker (frontend brief 5.4, canon brief 8) in the Truth Page's right column: the view of a {@link FormDraft}.
 * A search over name, id and mod; seven filters; recent and pinned at hand; for an item a count from 1 to its stack size
 * and its price for that count. What the Saint's Corpse does not allow yet is greyed with a lock and says what it takes; what
 * no part would open is only greyed.
 */
public final class FormPicker {
    /** The filters: every group of the draft by itself, all of them, and what he pinned or wrote last. */
    public static final int ALL = 0, PINNED = 6;
    public static final String[] FILTER_KEYS = {"all", "blocks", "fluids", "items", "creatures", "objects", "pinned"};
    private static final int TILE = 22;
    private static final int GAP = 2;
    private static final int COLS = 8;
    private static final int CHIP_H = 14;
    /** A line of what can be set about the chosen one: its count, or the buttons {@link #chips} has. */
    private static final int SETTING_H = CHIP_H + ChipRows.GAP;
    /**
     * Below the grid (pass H1-D4): a gap, the chosen line (13), one line of settings, then the note, then the price
     * and the charge (24 above the buttons); the note gets a line of its own, one line kept for it always so the grid
     * does not jump when a tile is chosen.
     */
    static final int FOOTER = 5 + 13 + SETTING_H + 24;
    static final int NOTE_MIN = 12;
    /** The box for a time of his own: its word in every language while it is empty. */
    private static final int SECONDS_W = 50;

    /** What the page does for the picker. */
    interface Host {
        void sound();

        void close();
    }

    /**
     * A small button below the chosen tile: its words, whether it is on, what locks it, what it does. Without a
     * {@code press} it is the box he types a time into.
     */
    private record Chip(int width, Component word, boolean on, @Nullable Component lock, @Nullable Runnable press) {
        static Chip button(Component word, boolean on, @Nullable Component lock, Runnable press) {
            return new Chip(PageDraw.chipWidth(word, lock != null), word, on, lock, press);
        }
    }

    /** What he pinned, by {@link Entry#key}, for this client session only (brief 5.4). */
    private static final Set<String> PINNED_SET = new LinkedHashSet<>();

    private final Host host;
    /** The change that is set up here; null before the first opening. */
    @Nullable
    private FormDraft form;
    private int filter = ALL;
    private String query = "";
    @Nullable
    private PageField field;
    private final PaperScroll scroll = new PaperScroll();
    /** What the filter and the search leave of the draft's entries; null when one of them has changed. */
    @Nullable
    private List<Entry> listed;
    /** The entries it was made of. */
    private List<Entry> all = List.of();
    private List<Integer> filters = List.of();
    @Nullable
    private PageField countField;
    /** Shows what {@link FormDraft#ownTime} says and gives it what he types. */
    @Nullable
    private PageField secondsField;
    private final List<Runnable> clicks = new ArrayList<>();
    private final List<int[]> boxes = new ArrayList<>();
    private int gridTop;
    private int gridBottom;
    private int gridX;
    private int gridW;

    private final PageHover hover;

    FormPicker(PageHover hover, Host host) {
        this.hover = hover;
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------- the list
    /** Shows this change; before the first {@link #render}. */
    void open(FormDraft form) {
        this.form = form;
        listed = null;
        scroll.home();
        filters = filters(form.entries());
        if (!filters.contains(filter)) {
            filter = ALL;
        }
        if (field != null) {
            field.setValue(query);
        }
    }

    /**
     * The entries a filter and a search show, in the list's order; PINNED shows the pinned first, then the recent.
     * Pure.
     */
    public static List<Entry> shown(List<Entry> all, int filter, SearchQuery query, Set<String> pinned, Set<String> recent) {
        List<Entry> out = new ArrayList<>();
        if (filter == PINNED) {
            for (Set<String> set : List.of(pinned, recent)) {
                for (String key : set) {
                    for (Entry e : all) {
                        if (e.key().equals(key) && !out.contains(e) && e.matches(query)) {
                            out.add(e);
                        }
                    }
                }
            }
            return out;
        }
        for (Entry e : all) {
            if ((filter == ALL || e.group() == filter) && e.matches(query)) {
                out.add(e);
            }
        }
        return out;
    }

    /** The filters worth a button for these entries. */
    public static List<Integer> filters(List<Entry> all) {
        List<Integer> out = new ArrayList<>(List.of(ALL));
        for (int group = BLOCKS; group < PINNED; group++) {
            int each = group;
            if (all.stream().anyMatch(e -> e.group() == each)) {
                out.add(group);
            }
        }
        out.add(PINNED);
        return out;
    }

    // ---------------------------------------------------------------------------------------------- drawing
    void initFields(net.minecraft.client.gui.Font font, java.util.function.Consumer<PageField> adder) {
        field = PageField.search(font, Component.translatable("gui.rotp_twoh.form.search"));
        field.setMaxLength(80);
        field.setHint(Component.translatable("gui.rotp_twoh.form.search"));
        field.setValue(query);
        field.setResponder(value -> {
            if (!value.equals(query)) {
                query = value;
                listed = null;
                scroll.home();
            }
        });
        adder.accept(field);
        countField = PageField.value(font, Component.translatable("gui.rotp_twoh.form.count"));
        countField.setMaxLength(3);
        countField.setFilter(s -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
        if (form != null) {
            countField.setValue(Integer.toString(form.count()));
        }
        countField.setResponder(value -> {
            if (!value.isEmpty() && form != null) {
                form.count(Integer.parseInt(value));
            }
        });
        adder.accept(countField);
        secondsField = PageField.value(font, Component.translatable("overwrite.rotp_twoh.unit.seconds"));
        secondsField.setResponder(text -> {
            Typed time = form == null ? null : form.ownTime();
            if (time != null && !time.text().equals(text)) {
                form.ownTime(FormDraft.into(form.chosen()), text);
                String taken = form.ownTime().text();
                if (!taken.equals(text)) {
                    secondsField.setValue(taken);
                }
            }
        });
        adder.accept(secondsField);
    }

    void hideFields() {
        if (field != null) {
            field.visible = false;
        }
        if (countField != null) {
            countField.visible = false;
        }
        if (secondsField != null) {
            secondsField.visible = false;
        }
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        boxes.add(new int[] {x, y, w, h});
        clicks.add(action);
    }

    /** Draws the picker in the right column; returns a tooltip for the hovered tile, if any. */
    @Nullable
    List<FormattedCharSequence> render(GuiGraphics g, PageLayout l, int mouseX, int mouseY, float partialTick) {
        boxes.clear();
        clicks.clear();
        List<FormattedCharSequence> tip = null;
        int rx = l.rightX();
        int rw = l.rightW();
        int y = l.top() + 1;
        if (field != null) {
            field.visible = true;
            field.place(rx, y, rw, PaperKit.CONTROL_HEIGHT);
            field.render(g, mouseX, mouseY, partialTick);
        }
        y += 21;
        ItemStack[] filterIcons = {new ItemStack(Items.COMPASS), new ItemStack(Items.GRASS_BLOCK),
            new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.DIAMOND), new ItemStack(Items.ZOMBIE_SPAWN_EGG),
            new ItemStack(Items.MINECART), ItemStack.EMPTY};
        int fx = rx;
        for (int i : filters) {
            boolean on = filter == i;
            boolean over = in(mouseX, mouseY, fx, y, 18, 18);
            if (i < PINNED) {
                PageDraw.filter(g, Component.empty(), fx, y, 18, 18, on, over);
                g.renderItem(filterIcons[i], fx + 1, y + 1);
            }
            else {
                PageDraw.iconFilter(g, PageDraw.STAR_ON, 9, fx, y, 18, on, over);
            }
            if (over) {
                tip = PageText.tip(Component.translatable("gui.rotp_twoh.form.filter." + FILTER_KEYS[i]));
            }
            final int f = i;
            click(fx, y, 18, 18, () -> {
                filter = f;
                listed = null;
                scroll.home();
                host.sound();
            });
            fx += 20;
        }
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.form.filter." + FILTER_KEYS[filter]), fx + 3, y + 5,
                rx + rw - fx - 3, INK);
        y += 21;
        if (listed == null || all != form.entries()) {
            all = form.entries();
            listed = shown(all, filter, SearchQuery.parse(query), PINNED_SET, FormDraft.recent());
        }
        List<Entry> list = listed;
        int fy = l.bottom() - 18;
        // the chosen tile's note (its lock or the server's refusal), measured before the grid
        Entry chosen = form.chosen();
        LineOffer offer = form.offer();
        Component note = chosen == null ? null : note(offer);
        int noteH = note != null ? PageDraw.bandHeight(note, rw) : 0;
        gridX = rx;
        gridW = rw;
        gridTop = y;
        int cap = form.countCap();
        List<List<Chip>> chips = chips(form);
        int settings = (cap > 1 ? SETTING_H : 0) + (chips.isEmpty() ? 0 : chipsHeight(chips, rx, rw) + ChipRows.GAP);
        // the footer keeps one line for them
        int more = Math.max(0, settings - SETTING_H);
        int rows = gridRows(y, fy - more, noteH);
        gridBottom = y + rows * (TILE + GAP) - GAP;
        int columns = columns(rw);
        int total = (list.size() + columns - 1) / columns;
        Map<Entry, Component> locks = form.locks();
        g.enableScissor(rx - 1, gridTop, rx + rw, gridBottom);
        int start = scroll.offset() / (TILE + GAP);
        for (int i = start * columns; i < list.size() && i < (start + rows + 1) * columns; i++) {
            Entry e = list.get(i);
            int gx = rx + (i % columns) * (TILE + GAP);
            int gy = gridTop + (i / columns - start) * (TILE + GAP);
            boolean over = in(mouseX, mouseY, gx, gy, TILE, TILE) && mouseY < gridBottom;
            Component locked = locks.get(e);
            boolean his = locked != FormDraft.NOT_HIS;
            PageDraw.tile(g, gx, gy, TILE, chosen != null && chosen.key().equals(e.key()), over && his);
            ResourceLocation sprite = FormDraft.sprite(e);
            if (FormDraft.living(e)) {
                PageDraw.typeIcon(g, e.id(), -1, gx + 3, gy + 3, false);
            }
            else if (FormDraft.portal(e) != null) {
                WalkingPortalRenderer.picture(g, FormDraft.portal(e), gx + 3, gy + 3);
            }
            else if (sprite != null) {
                g.blitSprite(sprite, gx + 3, gy + 3, 16, 16);
            }
            else {
                g.renderItem(form.stack(e), gx + 3, gy + 3);
            }
            if (locked != null) {
                // the core's "cannot use": the tile faded under paper, and a lock in its corner where a part would open it;
                // both over the item, which the game draws in front of the page
                g.pose().pushPose();
                g.pose().translate(0, 0, 300);
                g.fill(gx + 1, gy + 1, gx + TILE - 1, gy + TILE - 1, (PageDraw.PAPER_LIGHT & 0xFFFFFF) | 0xA0000000);
                if (his) {
                    PaperKit.glyph(g, PaperKit.Glyph.LOCK, gx + TILE - 9, gy + 1, INK_SOFT);
                }
                g.pose().popPose();
            }
            if (over) {
                // dark ink on the paper, as every page tooltip (pass H1-D2: these were left white)
                tip = PageText.tip(note(e, locked));
            }
            if (his && gy >= gridTop && gy + TILE <= gridBottom) {
                click(gx, gy, TILE, TILE, () -> choose(e));
            }
        }
        g.disableScissor();
        scroll.layout(gridTop, gridBottom - gridTop, Math.max(1, total) * (TILE + GAP));
        PageDraw.scrollbar(g, scroll, rx + rw - PaperScroll.BAR_W, gridTop, gridBottom, false);
        y = gridBottom + 5;
        if (countField != null) {
            countField.visible = cap > 1;
        }
        if (secondsField != null) {
            secondsField.visible = form.ownTime() != null;
        }
        if (chosen != null) {
            Entry e = chosen;
            PageDraw.star(g, rx, y, PINNED_SET.contains(e.key()));
            click(rx - 1, y - 1, 11, 11, () -> {
                if (!PINNED_SET.remove(e.key())) {
                    PINNED_SET.add(e.key());
                }
                listed = null;
                host.sound();
            });
            PageDraw.fitText(g, Component.literal(e.name()), rx + 12, y, rw - 12 - 80, INK);
            Component scarce = FormDraft.scarcity(e);
            if (scarce != null) {
                PageDraw.textRight(g, scarce, rx + rw, y, INK_SOFT);
            }
            y += 13;
            if (cap > 1) {
                Component label = Component.translatable("gui.rotp_twoh.form.count");
                PageDraw.text(g, label, rx, y + 2, INK_SOFT);
                int sx = rx + Math.max(28, PageDraw.width(label) + 6);
                PageDraw.button(g, Component.literal("-"), sx, y, 12, 12, form.count() > 1,
                        in(mouseX, mouseY, sx, y, 12, 12), null);
                click(sx, y, 12, 12, () -> setCount(form.count() - 1));
                if (countField != null) {
                    countField.place(sx + 14, y - 2, 30, 16);
                    countField.render(g, mouseX, mouseY, partialTick);
                }
                PageDraw.button(g, Component.literal("+"), sx + 46, y, 12, 12, form.count() < cap,
                        in(mouseX, mouseY, sx + 46, y, 12, 12), null);
                click(sx + 46, y, 12, 12, () -> setCount(form.count() + 1));
            }
            draw(g, chips, rx, y - 2 + (cap > 1 ? SETTING_H : 0), rw, mouseX, mouseY, partialTick);
            y += SETTING_H + more;
            // the note on its own lines, above the price (pass H1-D4: the lock was drawn over the price line)
            if (note != null) {
                PageDraw.band(g, rx, y, rw, note, offer.state() == LineOffer.State.LOCKED ? PaperKit.Glyph.LOCK
                        : PaperKit.Glyph.WARNING, offer.state() == LineOffer.State.REFUSED ? ERROR : INK_SOFT, null);
            }
            long price = form.price();
            long souls = form.souls();
            boolean short_ = price > souls;
            Component line = price == PagePrices.PENDING ? Component.translatable("gui.rotp_twoh.external.pending")
                    : price < 0 ? Component.translatable("gui.rotp_twoh.form.price", "—", OwText.souls(souls))
                    : short_ ? Component.translatable("gui.rotp_twoh.form.price_short", OwText.souls(price),
                            OwText.souls(price - souls))
                    : Component.translatable("gui.rotp_twoh.form.price", OwText.souls(price), OwText.souls(souls));
            PageDraw.fitText(g, line, rx, fy - 13, rw, short_ ? ERROR : price == PagePrices.PENDING ? INK_SOFT : INK);
        }
        Component inscribe = Component.translatable("gui.rotp_twoh.page.inscribe");
        int bw = Math.max(44, PageDraw.buttonWidth(inscribe, false));
        boolean can = chosen != null && offer.ready() && form.takes();
        PageDraw.button(g, inscribe, rx, fy, bw, 18, can, can && in(mouseX, mouseY, rx, fy, bw, 18), null);
        if (can) {
            click(rx, fy, bw, 18, this::inscribe);
        }
        hover.zone(g, rx, fy, bw, 18, form.busy());
        Component back = Component.translatable("gui.rotp_twoh.form.back");
        int kw = Math.max(44, PageDraw.buttonWidth(back, false));
        PageDraw.button(g, back, rx + bw + 3, fy, kw, 18, true, in(mouseX, mouseY, rx + bw + 3, fy, kw, 18), null);
        click(rx + bw + 3, fy, kw, 18, host::close);
        return tip;
    }

    /**
     * What stands between the chosen tile and its price: what it takes, the server's refusal of this very inscription
     * (stand_proof, or what cannot be made), else what goes with it; null for nothing. The souls he lacks stand in the
     * price line.
     */
    @Nullable
    private static Component note(LineOffer offer) {
        return offer.state() == LineOffer.State.LOCKED || offer.state() == LineOffer.State.REFUSED ? offer.reason()
                : offer.details().isEmpty() ? null : offer.details().getFirst();
    }

    /**
     * What there is to set about the chosen one: the options of a choice side by side, then in one line how long it lasts
     * and all that can be switched on.
     */
    private static List<List<Chip>> chips(FormDraft form) {
        List<List<Chip>> out = new ArrayList<>();
        List<Chip> last = new ArrayList<>();
        Typed ownTime = form.ownTime();
        for (Choice choice : form.choices()) {
            if (choice.id().equals(FormDraft.TIME) && ownTime != null) {
                last.addAll(time(form, choice, ownTime));
                continue;
            }
            out.add(choice.options().stream().map(option -> Chip.button(option.word(), option.id().equals(choice.chosen()),
                    option.lock(), () -> form.set(choice.id(), option.id()))).toList());
        }
        form.switches().forEach(each -> last.add(Chip.button(each.name(), each.on(), each.lock(),
                () -> form.turn(FormDraft.into(form.chosen()), each.id()))));
        if (!last.isEmpty()) {
            out.add(last);
        }
        return out;
    }

    /** One button that goes on to the next time that has words, and the box for one of his own, which puts the button out. */
    private static List<Chip> time(FormDraft form, Choice choice, Typed own) {
        List<Option> options = choice.options();
        boolean typed = !own.text().isEmpty();
        int now = typed ? -1 : options.stream().map(Option::id).toList().indexOf(choice.chosen());
        Option shown = options.get(Math.max(now, 0));
        String next = options.get((now + 1) % options.size()).id();
        int width = options.stream().mapToInt(option -> PageDraw.chipWidth(option.word(), option.lock() != null)).max().orElseThrow();
        return List.of(new Chip(width, shown.word(), !typed, shown.lock(), () -> form.set(choice.id(), next)),
                new Chip(SECONDS_W, own.hint(), false, null, null));
    }

    private static int[][] places(List<Chip> chips, int x, int w) {
        return ChipRows.place(chips.stream().mapToInt(Chip::width).toArray(), x, w, 0, CHIP_H);
    }

    private static int chipsHeight(List<List<Chip>> chips, int x, int w) {
        return chips.stream().mapToInt(row -> ChipRows.height(places(row, x, w)) + ChipRows.GAP).sum() - ChipRows.GAP;
    }

    /** Each of them from a line of its own; what is locked says what it takes in the hover window. */
    private void draw(GuiGraphics g, List<List<Chip>> chips, int x, int y, int w, int mouseX, int mouseY, float partialTick) {
        for (List<Chip> row : chips) {
            int[][] at = places(row, x, w);
            for (int i = 0; i < row.size(); i++) {
                Chip chip = row.get(i);
                int cx = at[i][0];
                int cy = y + at[i][1];
                int cw = at[i][2];
                hover.zone(g, cx, cy, cw, CHIP_H, chip.lock());
                if (chip.press() == null) {
                    secondsBox(g, chip.word(), cx, cy, cw, mouseX, mouseY, partialTick);
                    continue;
                }
                PageDraw.filter(g, chip.word(), cx, cy, cw, CHIP_H, chip.on(), in(mouseX, mouseY, cx, cy, cw, CHIP_H),
                        chip.lock() != null);
                click(cx, cy, cw, CHIP_H, () -> {
                    chip.press().run();
                    host.sound();
                });
            }
            y += ChipRows.height(at) + ChipRows.GAP;
        }
    }

    private void secondsBox(GuiGraphics g, Component hint, int x, int y, int w, int mouseX, int mouseY, float partialTick) {
        Typed time = form.ownTime();
        if (secondsField == null || time == null) {
            return;
        }
        if (!time.text().equals(secondsField.getValue())) {
            secondsField.setValue(time.text());
        }
        secondsField.setMaxLength(time.maxLength());
        secondsField.setHint(hint);
        secondsField.place(x, y, w, CHIP_H);
        secondsField.render(g, mouseX, mouseY, partialTick);
    }

    /** The tiles beside each other in a column {@code w} wide, next to its scroll bar: all eight in a full window. */
    private static int columns(int w) {
        return Math.clamp((w - PaperScroll.BAR_W + GAP) / (TILE + GAP), 1, COLS);
    }

    /**
     * How many rows of tiles fit between {@code top} and the buttons at {@code fy} with the footer below them and a note
     * {@code noteH} high (one line kept at least): the note then ends above the price line. Pure.
     */
    static int gridRows(int top, int fy, int noteH) {
        return Math.max(1, (fy - FOOTER - Math.max(NOTE_MIN, noteH) - top + GAP) / (TILE + GAP));
    }

    /** A tile's hover window: its name, how scarce it is and what it takes, where anything would open it. */
    static List<Component> note(Entry e, @Nullable Component locked) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(e.name()));
        Component scarce = FormDraft.scarcity(e);
        if (scarce != null) {
            lines.add(scarce);
        }
        if (locked != null && locked != FormDraft.NOT_HIS) {
            lines.add(locked);
        }
        return lines;
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    private void choose(Entry e) {
        form.choose(e);
        setCount(form.count());
    }

    private void setCount(int wanted) {
        form.count(wanted);
        if (countField != null) {
            countField.setValue(Integer.toString(form.count()));
        }
        host.sound();
    }

    private void inscribe() {
        if (form.write()) {
            host.sound();
            host.close();
        }
    }

    /** Enter writes the chosen one, as the button does. */
    void enter() {
        inscribe();
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        if (scroll.pressBar(mx, my, gridX + gridW - PaperScroll.BAR_W, TILE + GAP)) {
            return true;
        }
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (in(mx, my, b[0], b[1], b[2], b[3])) {
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    boolean scroll(double mx, double my, double amount) {
        if (in(mx, my, gridX, gridTop, gridW, gridBottom - gridTop)) {
            scroll.wheel(amount, TILE + GAP);
            return true;
        }
        return false;
    }

    boolean key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> scroll.page(-1, TILE + GAP);
            case GLFW.GLFW_KEY_PAGE_DOWN -> scroll.page(1, TILE + GAP);
            case GLFW.GLFW_KEY_HOME -> scroll.home();
            case GLFW.GLFW_KEY_END -> scroll.end();
            default -> {
                return false;
            }
        }
        return true;
    }

    PaperScroll grid() {
        return scroll;
    }
}
