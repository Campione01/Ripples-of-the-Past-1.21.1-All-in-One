package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.DimensionNames;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.PositionChoice;
import rotp.addons.twoh.client.overwrite.PositionChoice.Saved;
import rotp.addons.twoh.client.overwrite.PositionChoice.Way;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The destination row of a position operation's detail (audit C9): the ways as chips (a way the Saint's Corpse does
 * not allow yet is drawn locked and says which part lifts it), then what the way needs: the dimension and X, Y, Z for
 * coordinates, the return slots with what each holds, the second marked target of a swap, or one line saying what
 * happens. A list that can be long (the dimensions of a large pack, the marks) has a search field and pages of two chip
 * rows. The chosen destination goes out in the quote and the inscription alike, so the price shown is the price of that
 * very destination.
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

    /** Kept while he stays in one world: typed coordinates and chosen ways outlive the page that set them. */
    private static PositionChoice choice = new PositionChoice();
    @Nullable
    private static Object choiceWorld;
    @Nullable
    private PaperKit.Field fieldX;
    @Nullable
    private PaperKit.Field fieldY;
    @Nullable
    private PaperKit.Field fieldZ;
    @Nullable
    private PaperKit.Field fieldFind;
    private String find = "";
    /** Which list the search and the page offset belong to: a new list starts from its first page with no search. */
    private String listFor = "";
    private int offset;
    private boolean drawn;

    PositionChoice choice() {
        return choice;
    }

    // ---------------------------------------------------------------------------------------------- fields
    void initFields(Font font, Consumer<PaperKit.Field> adder) {
        fieldX = axis(font, "x", choice.x());
        fieldY = axis(font, "y", choice.y());
        fieldZ = axis(font, "z", choice.z());
        fieldFind = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.position.find"));
        fieldFind.setMaxLength(40);
        fieldFind.setHint(Component.translatable("gui.rotp_twoh.position.find").withColor(INK_FAINT & 0xFFFFFF));
        fieldFind.setValue(find);
        fieldFind.setResponder(value -> {
            if (!value.equals(find)) {
                find = value;
                offset = 0;
            }
        });
        fieldFind.visible = false;
        for (PaperKit.Field f : fields()) {
            adder.accept(f);
        }
    }

    private PaperKit.Field axis(Font font, String axis, String value) {
        PaperKit.Field field = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.position.axis." + axis));
        field.setMaxLength(12);
        field.setFilter(s -> s.chars().allMatch(c -> c == '~' || c == '-' || c == '.' || Character.isDigit(c)));
        field.setValue(value);
        field.setResponder(v -> typed());
        field.visible = false;
        return field;
    }

    private void typed() {
        if (fieldX != null && fieldY != null && fieldZ != null) {
            choice.coordinates(fieldX.getValue(), fieldY.getValue(), fieldZ.getValue());
        }
    }

    /** Before the frame: nothing of the picker shows until the detail draws it. */
    void beginFrame() {
        drawn = false;
        for (PaperKit.Field f : fields()) {
            f.visible = false;
        }
    }

    /** After the frame: fields the detail did not draw let go of the keyboard. */
    void endFrame() {
        for (PaperKit.Field f : fields()) {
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

    private List<PaperKit.Field> fields() {
        List<PaperKit.Field> out = new ArrayList<>(4);
        for (PaperKit.Field f : new PaperKit.Field[] {fieldX, fieldY, fieldZ, fieldFind}) {
            if (f != null) {
                out.add(f);
            }
        }
        return out;
    }

    void newPage() {
        Object world = Minecraft.getInstance().level;
        if (world != choiceWorld) {
            choiceWorld = world;
            choice = new PositionChoice();
            if (fieldX != null && fieldY != null && fieldZ != null) {
                fieldX.setValue("");
                fieldY.setValue("");
                fieldZ.setValue("");
            }
        }
        choice.newPage();
        offset = 0;
    }

    // ---------------------------------------------------------------------------------------------- the game's facts
    private static Vec3 here() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.position() : Vec3.ZERO;
    }

    private static ResourceLocation hereDimension() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.dimension().location() : Level.OVERWORLD.location();
    }

    private static Vec3 look() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.getLookAngle() : new Vec3(0, 0, 1);
    }

    /** His return points as the server last sent them. */
    static List<Saved> saved() {
        var payload = OwState.corpseLimits();
        if (payload == null) {
            return List.of();
        }
        List<Saved> out = new ArrayList<>();
        for (var point : payload.returnPoints()) {
            out.add(new Saved(point.slot(), point.dimension(), point.position()));
        }
        return out;
    }

    /** The dimensions this server named to the client, in the page's order. */
    private static List<ResourceLocation> dimensions() {
        List<ResourceLocation> all = new ArrayList<>();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            for (ResourceKey<Level> key : connection.levels()) {
                all.add(key.location());
            }
        }
        return PositionChoice.orderDimensions(all, hereDimension());
    }

    static Component dimensionName(ResourceLocation id) {
        return DimensionNames.of(id);
    }

    private boolean savedHere() {
        Saved point = PositionChoice.saved(saved(), choice.slot());
        return point != null && point.dimension().equals(hereDimension());
    }

    private static Map<String, Double> values(OpDef op) {
        return CorpseLimitText.values(op.id());
    }

    // ---------------------------------------------------------------------------------------------- what goes out
    @Nullable
    Way way(OpDef op, TargetKind kind) {
        return choice.way(op.id().getPath(), kind, savedHere());
    }

    /** The destination the quote and the inscription carry; null for the plain input and for none. */
    @Nullable
    PositionInput input(OpDef op, TargetKind kind) {
        Way way = way(op, kind);
        return way == null ? null : choice.input(way, here(), hereDimension(), look());
    }

    int secondRow(OpDef op, TargetKind kind) {
        Way way = way(op, kind);
        return way == null ? -1 : choice.secondRow(way);
    }

    /**
     * Why the destination cannot be written yet: what it lacks (coordinates, a saved point, the second mark), else
     * the part of the Saint's Corpse that would allow it; null when it can.
     */
    @Nullable
    Component blocked(OpDef op, TargetKind kind, int row, @Nullable OwModel.Page page) {
        Way way = way(op, kind);
        if (way == null) {
            return null;
        }
        String problem = choice.problem(way, kind, row, here(), hereDimension(), saved(), markRows(page));
        if (problem != null) {
            return Component.translatable("gui.rotp_twoh.position.problem." + problem);
        }
        return lock(op, choice.requirement(way, kind, hereDimension()));
    }

    @Nullable
    private static Component lock(OpDef op, Predicate<Map<String, Double>> needs) {
        if (needs.test(values(op))) {
            return null;
        }
        return CorpseLimitText.unlock(op.id(), needs).reason();
    }

    private static Set<Integer> markRows(@Nullable OwModel.Page page) {
        Set<Integer> rows = new HashSet<>();
        if (page != null) {
            for (OwModel.MarkRow m : page.marks()) {
                rows.add(m.row());
            }
        }
        return rows;
    }

    // ---------------------------------------------------------------------------------------------- drawing
    /** The room the detail keeps for the row: the most its ways need, so switching ways does not move the buttons. */
    static int height(OpDef op) {
        return switch (op.id().getPath()) {
            case "pos_banish" -> CHIP_H + 3 + LIST_H + 3 + FIELD_H + 3;
            case "pos_recall" -> CHIP_H + 3 + CHIP_H + 2 + LINE_H;
            case "pos_swap" -> CHIP_H + 3 + LIST_H + 3;
            case "pos_momentum" -> CHIP_H + 3 + LINE_H;
            default -> 0;
        };
    }

    void draw(GuiGraphics g, Page ui, OpDef op, TargetKind kind, int row, @Nullable OwModel.Page page, int x, int top,
            int w, int mouseX, int mouseY, float partialTick) {
        String path = op.id().getPath();
        List<Way> ways = PositionChoice.ways(path, kind);
        Way way = way(op, kind);
        if (way == null) {
            return;
        }
        drawn = true;
        int y = top;
        int cx = x;
        for (Way each : ways) {
            Component label = Component.translatable("gui.rotp_twoh.position.way." + key(each));
            // a coordinates chip is never locked: only another dimension is, on its own chip
            Component lock = each == Way.COORDINATES ? null : lock(op, choice.requirement(each, kind, hereDimension()));
            int cw = PageDraw.chipWidth(label, lock != null);
            if (cx + cw > x + w) {
                break;
            }
            boolean over = ui.hover(cx, y, cw, CHIP_H);
            PageDraw.filter(g, label, cx, y, cw, CHIP_H, each == way, over, lock != null);
            ui.note(g, cx, y, cw, CHIP_H, Component.translatable("gui.rotp_twoh.position.way." + key(each) + ".desc"),
                    lock);
            ui.hit(cx, y, cw, CHIP_H, () -> {
                choice.choose(path, each);
                ui.sound();
            });
            cx += cw + 2;
        }
        y += CHIP_H + 3;
        switch (way) {
            case COORDINATES -> coordinates(g, ui, op, x, y, w, mouseX, mouseY, partialTick);
            case GO_BACK, SAVE_HERE -> slots(g, ui, op, kind, way, x, y, w);
            case WITH_MARK -> seconds(g, ui, kind, row, page, x, y, w, mouseX, mouseY, partialTick);
            default -> PageDraw.fitText(g, line(op, way), x, y + 1, w, INK_SOFT);
        }
    }

    private static String key(Way way) {
        return way.name().toLowerCase(Locale.ROOT);
    }

    private static Component line(OpDef op, Way way) {
        if (way == Way.THROW) {
            double speed = CorpseLimitText.values(op.id()).getOrDefault("throw_speed", 1.5);
            return Component.translatable("gui.rotp_twoh.position.line.throw", OwText.oneDecimal(speed));
        }
        return Component.translatable("gui.rotp_twoh.position.line." + key(way));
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
        if (chips.isEmpty()) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.position.none_found"), x + Math.min(FIND_W, w / 3)
                    + 4, y + 4, w - Math.min(FIND_W, w / 3) - 4, INK_FAINT);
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
            int cw = Math.min(w, PageDraw.chipWidth(chip.label(), chip.lock() != null));
            boolean last = line == 1;
            int remaining = chips.size() - i;
            Component more = Component.translatable("gui.rotp_twoh.position.more", remaining);
            int moreW = PageDraw.chipWidth(more, false);
            int room = x + w - cx - (last && remaining > 1 ? moreW + 2 : 0);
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
            ui.note(g, cx, rowY[line], cw, CHIP_H, chip.lock());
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
        ResourceLocation hereDim = hereDimension();
        choice.fill(here(), hereDim);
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
        Component crossLock = lock(op, values -> values.getOrDefault("cross_dimension", 0.0) != 0);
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
        PaperKit.Field[] all = {fieldX, fieldY, fieldZ};
        String[] axes = {"X", "Y", "Z"};
        int cell = (w - 6) / 3;
        for (int i = 0; i < 3; i++) {
            int fx = x + i * (cell + 3);
            PageDraw.text(g, axes[i], fx, y + 4, INK_SOFT);
            PaperKit.Field f = all[i];
            if (f != null) {
                f.visible = true;
                f.place(fx + 8, y, cell - 8, FIELD_H);
                f.render(g, mouseX, mouseY, partialTick);
            }
        }
    }

    private void slots(GuiGraphics g, Page ui, OpDef op, TargetKind kind, Way way, int x, int y, int w) {
        List<Saved> saved = saved();
        int chosen = choice.slot();
        int cx = x;
        for (int s = 0; s < PositionChoice.MAX_SLOTS; s++) {
            Saved point = PositionChoice.saved(saved, s);
            Component label = Component.translatable("gui.rotp_twoh.position.slot", s + 1);
            int slot = s;
            choice.slot(slot);
            Component lock = lock(op, choice.requirement(way, kind, hereDimension()));
            choice.slot(chosen);
            int cw = PageDraw.chipWidth(label, lock != null);
            if (cx + cw > x + w) {
                break;
            }
            boolean over = ui.hover(cx, y, cw, CHIP_H);
            PageDraw.filter(g, label, cx, y, cw, CHIP_H, slot == chosen, over, lock != null);
            if (point != null) {
                // a slot that holds a point is underlined
                g.fill(cx + 3, y + CHIP_H - 2, cx + cw - 3, y + CHIP_H - 1, INK_SOFT);
            }
            ui.note(g, cx, y, cw, CHIP_H, point != null ? where(point)
                    : Component.translatable("gui.rotp_twoh.position.slot.empty"), lock);
            ui.hit(cx, y, cw, CHIP_H, () -> {
                choice.slot(slot);
                ui.sound();
            });
            cx += cw + 2;
        }
        y += CHIP_H + 2;
        Saved point = PositionChoice.saved(saved, chosen);
        Component text = way == Way.SAVE_HERE
                ? Component.translatable(point != null ? "gui.rotp_twoh.position.line.save_over"
                        : "gui.rotp_twoh.position.line.save_here", chosen + 1)
                : point != null ? Component.translatable("gui.rotp_twoh.position.line.go_back", where(point))
                        : Component.translatable("gui.rotp_twoh.position.slot.empty");
        PageDraw.fitText(g, text, x, y + 1, w, point == null && way == Way.GO_BACK ? ERROR : INK_SOFT);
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
        return Component.translatable("gui.rotp_twoh.position.pinned." + p.key(), args);
    }

    static Component where(Saved point) {
        return Component.translatable("gui.rotp_twoh.position.where", dimensionName(point.dimension()),
                (int) Math.floor(point.position().x), (int) Math.floor(point.position().y),
                (int) Math.floor(point.position().z));
    }

    private void seconds(GuiGraphics g, Page ui, TargetKind kind, int row, @Nullable OwModel.Page page, int x, int y,
            int w, int mouseX, int mouseY, float partialTick) {
        List<Chip> chips = new ArrayList<>();
        boolean any = false;
        if (page != null) {
            for (OwModel.MarkRow m : page.marks()) {
                if (kind == TargetKind.MARK && m.row() == row) {
                    continue;
                }
                any = true;
                if (!PositionChoice.matches(find, m.name().getString(), m.type().toString())) {
                    continue;
                }
                int target = m.row();
                chips.add(new Chip(m.name(), m.row() == choice.second(), null, () -> choice.second(target)));
            }
        }
        if (!any) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.position.line.no_second"), x, y + 1, w,
                    INK_FAINT);
            return;
        }
        chipList(g, ui, "second", chips, x, y, w, mouseX, mouseY, partialTick);
    }
}
