package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.PositionChoice;
import rotp.addons.twoh.client.overwrite.PositionChoice.Saved;
import rotp.addons.twoh.client.overwrite.PositionChoice.Way;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.api.world.DimensionNames;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * The destination row of a position operation's detail (audit C9): the ways as chips (a way the Saint's Corpse does
 * not allow yet is drawn locked and says which part lifts it), then what the way needs: the dimension and X, Y, Z for
 * coordinates, the return slots with what each holds, the second marked target of a swap, or one line saying what
 * happens. A list that can be long (the dimensions of a large pack, the marks) has a search field and pages of two chip
 * rows. What is chosen, and what holds it back, is {@link Places}.
 */
public final class PositionPicker {
    /** What the page lends the picker for one frame. */
    interface Page {
        boolean hover(int x, int y, int w, int h);

        void hit(int x, int y, int w, int h, Runnable action);

        void tip(Component... lines);

        /** A note for the page's hover window over this place. */
        void note(GuiGraphics g, int x, int y, int w, int h, Component... lines);

        void sound();
    }

    private static final int CHIP_H = 14;
    private static final int LINE_H = 12;
    private static final int FIELD_H = 16;
    private static final int ROW_GAP = 2;
    /** A searchable chip list: the search field and chips share the first row, more chips fill the second. */
    private static final int LIST_H = FIELD_H + ROW_GAP + CHIP_H;
    private static final int FIND_W = 64;

    private final ClientPlaces places;
    @Nullable
    private PageField fieldX;
    @Nullable
    private PageField fieldY;
    @Nullable
    private PageField fieldZ;
    @Nullable
    private PageField fieldFind;
    private String find = "";
    /** Which list the search and the page offset belong to: a new list starts from its first page with no search. */
    private String listFor = "";
    private int offset;
    private boolean drawn;

    PositionPicker(ClientPlaces places) {
        this.places = places;
    }

    // ---------------------------------------------------------------------------------------------- fields
    void initFields(Font font, Consumer<PageField> adder) {
        PositionChoice choice = places.choice();
        fieldX = axis(font, "x", choice.x());
        fieldY = axis(font, "y", choice.y());
        fieldZ = axis(font, "z", choice.z());
        fieldFind = PageField.search(font, Component.translatable("gui.rotp_twoh.position.find"));
        fieldFind.setMaxLength(40);
        fieldFind.setHint(Component.translatable("gui.rotp_twoh.position.find"));
        fieldFind.setValue(find);
        fieldFind.setResponder(value -> {
            if (!value.equals(find)) {
                find = value;
                offset = 0;
            }
        });
        fieldFind.visible = false;
        for (PageField f : fields()) {
            adder.accept(f);
        }
    }

    private PageField axis(Font font, String axis, String value) {
        PageField field = PageField.value(font, Component.translatable("gui.rotp_twoh.position.axis." + axis));
        field.setMaxLength(12);
        field.setFilter(s -> s.chars().allMatch(c -> c == '~' || c == '-' || c == '.' || Character.isDigit(c)));
        field.setValue(value);
        field.setResponder(v -> typed());
        field.visible = false;
        return field;
    }

    private void typed() {
        if (fieldX != null && fieldY != null && fieldZ != null) {
            places.choice().coordinates(fieldX.getValue(), fieldY.getValue(), fieldZ.getValue());
        }
    }

    /** Before the frame: nothing of the picker shows until the detail draws it. */
    void beginFrame() {
        drawn = false;
        for (PageField f : fields()) {
            f.visible = false;
        }
    }

    /** After the frame: fields the detail did not draw let go of the keyboard. */
    void endFrame() {
        for (PageField f : fields()) {
            if (!f.visible) {
                f.setFocused(false);
            }
        }
    }

    boolean typing() {
        return drawn && fields().stream().anyMatch(f -> f.visible && f.isFocused());
    }

    void stopTyping() {
        fields().forEach(f -> f.setFocused(false));
    }

    private List<PageField> fields() {
        List<PageField> out = new ArrayList<>(4);
        for (PageField f : new PageField[] {fieldX, fieldY, fieldZ, fieldFind}) {
            if (f != null) {
                out.add(f);
            }
        }
        return out;
    }

    void newPage() {
        if (places.newPage() && fieldX != null && fieldY != null && fieldZ != null) {
            fieldX.setValue("");
            fieldY.setValue("");
            fieldZ.setValue("");
        }
        offset = 0;
    }

    /** The dimensions this server named to the client, in the page's order. */
    private List<ResourceLocation> dimensions() {
        List<ResourceLocation> all = new ArrayList<>();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            for (ResourceKey<Level> key : connection.levels()) {
                all.add(key.location());
            }
        }
        return PositionChoice.orderDimensions(all, places.world());
    }

    static Component dimensionName(ResourceLocation id) {
        return DimensionNames.of(id);
    }

    // ---------------------------------------------------------------------------------------------- drawing
    private static Component wayLabel(Way way) {
        return Component.translatable("gui.rotp_twoh.position.way." + key(way));
    }

    private static Component slotLabel(int slot) {
        return Component.translatable("gui.rotp_twoh.position.slot", slot + 1);
    }

    /** The most the chips can take: each with room for its lock, so that a lock that comes or goes moves nothing. */
    private static int chipsHeight(Stream<Component> labels, int w) {
        return ChipRows.height(ChipRows.place(labels.mapToInt(label -> PageDraw.chipWidth(label, true)).toArray(), 0, w, 0,
                CHIP_H));
    }

    private static int waysHeight(OpDef op, TargetKind kind, int w) {
        return chipsHeight(PositionChoice.ways(op.id().getPath(), kind).stream().map(PositionPicker::wayLabel), w);
    }

    private static int slotsHeight(int w) {
        return chipsHeight(IntStream.range(0, PositionChoice.MAX_SLOTS).mapToObj(PositionPicker::slotLabel), w);
    }

    /** The marks a swap can take beside its target; an erased one has no body until Restore Truth brings it back. */
    private static List<OwModel.MarkRow> others(@Nullable OwModel.Page page, TargetKind kind, int row) {
        return page == null ? List.of() : page.marks().stream()
                .filter(m -> !m.erased() && (kind != TargetKind.MARK || m.row() != row)).toList();
    }

    /** The room the detail keeps for the row: the most its ways need, so switching ways does not move the buttons. */
    static int height(OpDef op, TargetKind kind, int row, @Nullable OwModel.Page page, int w) {
        return switch (op.id().getPath()) {
            case "pos_banish" -> waysHeight(op, kind, w) + 3 + LIST_H + 3 + FIELD_H + 3;
            case "pos_recall" -> waysHeight(op, kind, w) + 3 + slotsHeight(w) + 2 + LINE_H;
            case "pos_swap" -> waysHeight(op, kind, w) + 3 + (others(page, kind, row).isEmpty() ? 0 : LIST_H + 3);
            case "pos_momentum" -> waysHeight(op, kind, w) + 3 + LINE_H;
            default -> 0;
        };
    }

    void draw(GuiGraphics g, Page ui, OpDef op, TargetKind kind, int row, @Nullable OwModel.Page page, int x, int top,
            int w, int mouseX, int mouseY, float partialTick) {
        String path = op.id().getPath();
        List<Way> ways = PositionChoice.ways(path, kind);
        Way way = places.way(op, kind);
        if (way == null) {
            return;
        }
        drawn = true;
        List<Component> locks = new ArrayList<>();
        for (Way each : ways) {
            locks.add(places.wayLock(op, kind, each));
        }
        int[][] at = ChipRows.place(IntStream.range(0, ways.size()).map(i -> PageDraw.chipWidth(wayLabel(ways.get(i)),
                locks.get(i) != null)).toArray(), x, w, 0, CHIP_H);
        for (int i = 0; i < ways.size(); i++) {
            Way each = ways.get(i);
            Component lock = locks.get(i);
            int cx = at[i][0];
            int cy = top + at[i][1];
            int cw = at[i][2];
            PageDraw.filter(g, wayLabel(each), cx, cy, cw, CHIP_H, each == way, ui.hover(cx, cy, cw, CHIP_H),
                    lock != null);
            ui.note(g, cx, cy, cw, CHIP_H, lock);
            ui.hit(cx, cy, cw, CHIP_H, () -> {
                places.choice().choose(path, each);
                ui.sound();
            });
        }
        int y = top + waysHeight(op, kind, w) + 3;
        // the other ways need nothing under their chips: the chip says what happens
        switch (way) {
            case COORDINATES -> coordinates(g, ui, op, x, y, w, mouseX, mouseY, partialTick);
            case GO_BACK, SAVE_HERE -> slots(g, ui, op, kind, way, x, y, w);
            case WITH_MARK -> seconds(g, ui, kind, row, page, x, y, w, mouseX, mouseY, partialTick);
            default -> {
            }
        }
    }

    private static String key(Way way) {
        return way.name().toLowerCase(Locale.ROOT);
    }

    /** One chip of a searchable list. */
    private record Chip(Component label, boolean chosen, @Nullable Component lock, Runnable pick) {}

    /**
     * The search field, then the chips that match it in two rows from the current page; when more match than fit, the
     * last place shows how many are left and turns the page.
     */
    private void chipList(GuiGraphics g, Page ui, String list, List<Chip> chips, int x, int y, int w, int mouseX,
            int mouseY, float partialTick) {
        if (!list.equals(listFor)) {
            listFor = list;
            offset = 0;
            find = "";
            if (fieldFind != null) {
                fieldFind.setValue("");
            }
        }
        if (fieldFind != null) {
            fieldFind.visible = true;
            fieldFind.place(x, y, Math.min(FIND_W, w / 3), FIELD_H);
            fieldFind.render(g, mouseX, mouseY, partialTick);
        }
        // a search that finds nothing leaves the place blank
        if (chips.isEmpty()) {
            return;
        }
        if (offset >= chips.size()) {
            offset = 0;
        }
        int[] rowStart = {x + Math.min(FIND_W, w / 3) + 4, x};
        int[] rowY = {y + 1, y + FIELD_H + ROW_GAP};
        int line = 0;
        int cx = rowStart[0];
        int shown = 0;
        for (int i = offset; i < chips.size(); i++) {
            Chip chip = chips.get(i);
            boolean last = line == 1;
            int remaining = chips.size() - i;
            Component more = Component.translatable("gui.rotp_twoh.position.more", remaining);
            int moreW = remaining > 1 ? PageDraw.chipWidth(more, false) + 2 : 0;
            int wanted = PageDraw.chipWidth(chip.label(), chip.lock() != null);
            // the longest name still has its place in the last row, or its page would never show it
            int cw = Math.min(w - moreW, wanted);
            int room = x + w - cx - (last ? moreW : 0);
            if (cw > room) {
                if (!last) {
                    line = 1;
                    cx = rowStart[1];
                    i--;
                    continue;
                }
                break;
            }
            boolean over = ui.hover(cx, rowY[line], cw, CHIP_H);
            PageDraw.filter(g, chip.label(), cx, rowY[line], cw, CHIP_H, chip.chosen(), over, chip.lock() != null);
            ui.note(g, cx, rowY[line], cw, CHIP_H, cw < wanted ? chip.label() : null, chip.lock());
            ui.hit(cx, rowY[line], cw, CHIP_H, () -> {
                chip.pick().run();
                ui.sound();
            });
            cx += cw + 2;
            shown++;
        }
        if (offset + shown < chips.size() || offset > 0) {
            int left = chips.size() - offset - shown;
            Component more = left > 0 ? Component.translatable("gui.rotp_twoh.position.more", left)
                    : Component.translatable("gui.rotp_twoh.position.first");
            int mw = PageDraw.chipWidth(more, false);
            if (cx + mw > x + w && line == 0) {
                line = 1;
                cx = rowStart[1];
            }
            int mx = Math.min(cx, x + w - mw);
            boolean over = ui.hover(mx, rowY[line], mw, CHIP_H);
            PageDraw.filter(g, more, mx, rowY[line], mw, CHIP_H, false, over, false);
            int seen = shown;
            ui.hit(mx, rowY[line], mw, CHIP_H, () -> {
                offset = PositionChoice.nextOffset(offset, seen, chips.size());
                ui.sound();
            });
        }
    }

    private void coordinates(GuiGraphics g, Page ui, OpDef op, int x, int y, int w, int mouseX, int mouseY,
            float partialTick) {
        PositionChoice choice = places.choice();
        ResourceLocation hereDim = places.world();
        choice.fill(places.here(), hereDim);
        if (fieldX != null && fieldY != null && fieldZ != null && fieldX.getValue().isEmpty()
                && fieldY.getValue().isEmpty() && fieldZ.getValue().isEmpty()) {
            // each setValue answers through typed(), which reads all three fields: take the values first
            String typedX = choice.x();
            String typedY = choice.y();
            String typedZ = choice.z();
            fieldX.setValue(typedX);
            fieldY.setValue(typedY);
            fieldZ.setValue(typedZ);
        }
        Component crossLock = places.worldLock(op);
        List<Chip> chips = new ArrayList<>();
        for (ResourceLocation d : dimensions()) {
            Component name = dimensionName(d);
            if (!PositionChoice.matches(find, name.getString(), d.toString())) {
                continue;
            }
            Component lock = d.equals(hereDim) ? null : crossLock;
            // the id is searchable but never shown (coordinator 12-03)
            chips.add(new Chip(name, d.equals(choice.dimension()), lock, () -> choice.dimension(d)));
        }
        chipList(g, ui, "dimension", chips, x, y, w, mouseX, mouseY, partialTick);
        y += LIST_H + 3;
        PageField[] all = {fieldX, fieldY, fieldZ};
        String[] axes = {"X", "Y", "Z"};
        int cell = (w - 6) / 3;
        for (int i = 0; i < 3; i++) {
            int fx = x + i * (cell + 3);
            PageDraw.text(g, axes[i], fx, y + 4, INK_SOFT);
            PageField f = all[i];
            if (f != null) {
                f.visible = true;
                f.place(fx + 8, y, cell - 8, FIELD_H);
                f.render(g, mouseX, mouseY, partialTick);
            }
        }
    }

    private void slots(GuiGraphics g, Page ui, OpDef op, TargetKind kind, Way way, int x, int y, int w) {
        List<Saved> saved = places.saved();
        int chosen = places.choice().slot();
        List<Component> locks = places.slotLocks(op, kind, way);
        int[][] at = ChipRows.place(IntStream.range(0, locks.size()).map(s -> PageDraw.chipWidth(slotLabel(s),
                locks.get(s) != null)).toArray(), x, w, 0, CHIP_H);
        for (int s = 0; s < locks.size(); s++) {
            Saved point = PositionChoice.saved(saved, s);
            Component lock = locks.get(s);
            int slot = s;
            int cx = at[s][0];
            int cy = y + at[s][1];
            int cw = at[s][2];
            PageDraw.filter(g, slotLabel(s), cx, cy, cw, CHIP_H, slot == chosen, ui.hover(cx, cy, cw, CHIP_H),
                    lock != null);
            if (point != null) {
                // a slot that holds a point is underlined
                g.fill(cx + 3, cy + CHIP_H - 2, cx + cw - 3, cy + CHIP_H - 1, INK_SOFT);
            }
            // an empty slot is the one without the underline
            ui.note(g, cx, cy, cw, CHIP_H, point != null ? where(point) : null, lock);
            ui.hit(cx, cy, cw, CHIP_H, () -> {
                places.choice().slot(slot);
                ui.sound();
            });
        }
        y += slotsHeight(w) + 2;
        Saved point = PositionChoice.saved(saved, chosen);
        if (way == Way.GO_BACK && point != null) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.position.line.go_back", where(point)), x, y + 1, w,
                    INK_SOFT);
        }
    }

    /** A wheel slot's destination line (the Quick Write tab, the wheel), or null when the pin keeps the default. */
    @Nullable
    public static Component pinned(@Nullable PositionInput input) {
        PositionChoice.Pinned p = PositionChoice.pinned(input);
        if (p == null) {
            return null;
        }
        Object[] args = p.args().toArray();
        if (args.length > 0 && args[0] instanceof ResourceLocation dimension) {
            args[0] = dimensionName(dimension);
        }
        return Component.translatable("gui.rotp_twoh.position." + p.key(), args);
    }

    static Component where(Saved point) {
        return Component.translatable("gui.rotp_twoh.position.where", dimensionName(point.dimension()),
                (int) Math.floor(point.position().x), (int) Math.floor(point.position().y),
                (int) Math.floor(point.position().z));
    }

    private void seconds(GuiGraphics g, Page ui, TargetKind kind, int row, @Nullable OwModel.Page page, int x, int y,
            int w, int mouseX, int mouseY, float partialTick) {
        List<OwModel.MarkRow> others = others(page, kind, row);
        // without one the refusal below the price says it
        if (others.isEmpty()) {
            return;
        }
        List<Chip> chips = new ArrayList<>();
        for (OwModel.MarkRow m : others) {
            if (!PositionChoice.matches(find, m.name().getString(), m.type().toString())) {
                continue;
            }
            int target = m.row();
            chips.add(new Chip(m.name(), target == places.choice().second(), null,
                    () -> places.choice().second(target)));
        }
        chipList(g, ui, "second", chips, x, y, w, mouseX, mouseY, partialTick);
    }
}
