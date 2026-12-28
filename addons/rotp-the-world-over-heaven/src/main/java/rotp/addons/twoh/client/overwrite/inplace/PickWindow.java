package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineControl;
import rotp.addons.twoh.client.overwrite.line.LineEntry;
import rotp.addons.twoh.client.overwrite.line.LineIcon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.line.LineWay;
import rotp.addons.twoh.client.overwrite.line.TruthLine;
import rotp.addons.twoh.client.overwrite.line.TruthLines;
import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.utils.GuiSprites;
import rotp.core.client.ui.utils.ScrollGrip;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor.ARGB32;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * The window to pick one of many by its picture, beside the target: what a thing turns into. Each way of the line that has
 * such things has a tab; what else can be set about it stands below the pictures. He can walk while it is open, and it goes
 * back to the words beside the target.
 */
final class PickWindow extends Screen implements ScreenLetsUseWASD {
    private static final int SEARCH_LENGTH = 64;
    private static final Component SEARCH_WORD = Component.translatable("gui.rotp_twoh.page.search");
    private static final Component WRITE_WORD = Component.translatable("gui.rotp_twoh.lines.write");
    private static final int OPAQUE = 0xFF000000;
    /** Over the models in the slots, which the game draws in front of the picture. */
    private static final int OVER_ICONS = 300;

    /** One of the way's controls beside what is picked. */
    private interface Setting {
        AbstractWidget widget();

        /** Takes in how its control stands now; false when this control is another's. */
        boolean show(LineControl control);

        /** For {@link PickSettings}. Never less than it was: what stands beside it stays where it is. */
        int breadth();
    }

    private final TruthLines source;
    private final String line;
    private String way;

    private int left;
    private int top;
    private int wide = PickLook.WIDTH;
    private int bottom;
    private int foot;
    private List<LineWay> tabs = List.of();
    private List<LineEntry> entries = List.of();
    /** This tab has creatures, also while a search finds none of them. */
    private boolean creatures;
    /** In their order. One that is gone for now is not seen but keeps its place, so that none slips away from the mouse. */
    private final List<Setting> settings = new ArrayList<>();
    @Nullable
    private Field search;
    private String searched = "";
    @Nullable
    private WriteButton write;
    private final RestingMouse mouse = new RestingMouse();
    private final PickRows rows = new PickRows();
    /** In rows; the grid stands on whole ones. */
    private double scrolled;
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return scrolled;
        }

        @Override
        public double max() {
            return rows.last();
        }

        @Override
        public double viewport() {
            return rows.inSight();
        }

        @Override
        public void scrollTo(double amount) {
            scrolled = Math.clamp(amount, 0, rows.last());
        }
    }, PickLook.THUMB_LEAST);

    PickWindow(TruthLines source, String line, String way) {
        super(SEARCH_WORD);
        this.source = source;
        this.line = line;
        this.way = way;
    }

    boolean isOf(TruthLines other) {
        return source == other;
    }

    @Nullable
    private LineWay way() {
        TruthLine now = source.line(line);
        return now == null ? null : now.way(way);
    }

    @Nullable
    private LineControl.Picker picker() {
        LineWay now = way();
        return now != null && LineList.pictures(now) ? (LineControl.Picker) now.controls().getFirst() : null;
    }

    // ---------------------------------------------------------------------------------------------- what stands where
    /** As it opens, and when the game's own window gets another size. From then on it stays where it is, wherever the target goes. */
    @Override
    protected void init() {
        TruthLine now = source.line(line);
        if (now == null || picker() == null) {
            onClose();
            return;
        }
        tabs = now.ways().stream().filter(LineList::pictures).toList();
        Area target = LinesView.area(source.target());
        int beside = target == null || target.cut() ? width : (int) Math.ceil(target.right()) + LinesLook.FROM_TARGET;
        int rightmost = width - LinesLook.FROM_SCREEN_EDGE - PickLook.WIDTH;
        left = beside <= rightmost ? Math.max(beside, 0) : Math.min(rightmost, width / 2 + LinesLook.ASIDE_X);
        if (height < PickLook.LOW_SCREEN) {
            left = Math.min(rightmost, left + PickLook.FURTHER_ON_LOW_SCREEN);
        }
        settings.clear();
        search = addRenderableWidget(new Field(font, PickLook.SEARCH_HEIGHT, SEARCH_WORD, SEARCH_LENGTH));
        search.setValue(searched);
        search.setResponder(this::search);
        write = addRenderableWidget(new WriteButton());
        read();
        showPicked();
    }

    /** He walks on: nothing has the keys until he goes to it. */
    @Override
    protected void setInitialFocus() {}

    /** Puts everything where it belongs. The tabs stay where they are: all that makes it longer or shorter does so below. */
    private void place(@Nullable Component title) {
        PickSettings places = settings(PickLook.WIDTH);
        rows.above(places.rows());
        PickSettings narrower = settings(PickLook.WIDTH_WITHOUT_TRACK);
        wide = PickLook.WIDTH;
        if (!rows.overflow() && narrower.isAsGoodAs(places)) {
            places = narrower;
            wide = PickLook.WIDTH_WITHOUT_TRACK;
        }
        int choicesY = PickLook.CHOICES_Y - (PickRows.MOST - rows.inSight()) * PickLook.SLOT_SIZE;
        int longer = choicesY - PickLook.CHOICES_Y + (places.rows() - 1) * PickLook.CHOICE_ROW;
        top = Math.min((height - PickLook.HEIGHT - PickLook.TAB_RISE) / 2 + PickLook.TAB_RISE, height - PickLook.HEIGHT - longer);
        bottom = top + PickLook.HEIGHT + longer;
        foot = top + PickLook.CHOICES_Y + longer + PickLook.FOOT;
        for (int i = 0; i < settings.size(); i++) {
            AbstractWidget widget = settings.get(i).widget();
            PickSettings.Place at = places.at(i);
            widget.setWidth(at.width());
            widget.setPosition(left + PickLook.MARGIN + at.x(), top + choicesY + at.row() * PickLook.CHOICE_ROW);
        }
        if (getFocused() instanceof AbstractWidget widget && !widget.visible) {
            setFocused(null);
        }
        int searchX = title == null ? PickLook.MARGIN
                : Math.max(PickLook.SEARCH_X, PickLook.MARGIN + font.width(title) + PickLook.FROM_TITLE);
        search.setPosition(left + searchX, top + PickLook.SEARCH_Y);
        search.setWidth(wide - PickLook.MARGIN - searchX);
        write.setPosition(left + wide - PickLook.MARGIN - write.getWidth(), foot);
        grip.bar(left + PickLook.TRACK_X + 1, top + PickLook.GRID_Y + 1, PickLook.TRACK_WIDTH - 2,
                rows.inSight() * PickLook.SLOT_SIZE - 2);
        grip.area(left, top, left + wide, bottom);
    }

    /** As they stand in a window of this width. */
    private PickSettings settings(int window) {
        return PickSettings.of(settings.stream().map(Setting::breadth).toList(), window - 2 * PickLook.MARGIN);
    }

    /** What the source has to offer now: one thing he sets can open another or take it away. Closes when it has nothing. */
    private void read() {
        LineControl.Picker picker = picker();
        if (picker == null) {
            onClose();
            return;
        }
        takeIn(way().controls());
        List<LineEntry> now = source.entries(line, way, picker.id(), searched);
        // the source gives the same list for as long as nothing about it changes, and it may be long
        if (now != entries) {
            entries = now;
            creatures |= now.stream().anyMatch(entry -> entry.icon() instanceof LineIcon.Being);
        }
        rows.list(entries.size(), !searched.isEmpty());
        write.stand(source.offer(line, way));
        place(picker.window().title());
        scrolled = Math.clamp(scrolled, 0, rows.last());
    }

    private void takeIn(List<LineControl> controls) {
        List<Setting> there = new ArrayList<>();
        int at = 0;
        for (LineControl control : controls) {
            Setting its = null;
            for (Setting each : settings) {
                if (each.show(control)) {
                    its = each;
                }
            }
            if (its == null) {
                its = setting(control);
                if (its == null) {
                    continue;
                }
                settings.add(at, its);
                addRenderableWidget(its.widget());
            }
            there.add(its);
            at = settings.indexOf(its) + 1;
        }
        settings.forEach(each -> each.widget().visible = there.contains(each));
    }

    /** Null for what stands elsewhere, for a choice that leaves none, and for what has to be typed: that is for the book. */
    @Nullable
    private Setting setting(LineControl control) {
        return switch (control) {
            case LineControl.Choice choice when choice.options().size() > 1 -> new ChoiceButton(choice);
            case LineControl.Switch one -> new SwitchButton(one);
            default -> null;
        };
    }

    private void showPicked() {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).picked()) {
                int row = i / PickLook.COLUMNS;
                scrolled = Math.max(0, Math.clamp(scrolled, row - rows.inSight() + 1, row));
            }
        }
    }

    private void search(String words) {
        if (!words.equals(searched)) {
            searched = words;
            scrolled = 0;
            read();
        }
    }

    @Override
    public void tick() {
        if (!TargetLines.isOpenOn(source)) {
            onClose();
        }
        else {
            read();
        }
    }

    // ---------------------------------------------------------------------------------------------- what he does
    private void change(String control, LineChange change) {
        source.change(line, way, control, change);
        read();
    }

    private boolean typing() {
        return getFocused() instanceof Field field && field.canConsumeInput();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean taken = grip.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
        if (!(typing() && getFocused().isMouseOver(mouseX, mouseY))) {
            // a button that was clicked does not keep the keys either: Enter writes
            setFocused(null);
        }
        if (taken) {
            return true;
        }
        int tab = tabAt(mouseX, mouseY);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && tab >= 0) {
            turnTo(tabs.get(tab));
            return true;
        }
        LineControl.Picker picker = picker();
        LineEntry entry = picker == null ? null : entryAt(mouseX, mouseY);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && entry != null) {
            if (entry.lock() == null) {
                change(picker.id(), new LineChange.Pick(entry.id()));
            }
            else {
                say(entry.lock());
            }
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && !within(mouseX, mouseY)) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double byX, double byY) {
        return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, byX, byY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return grip.mouseReleased(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double byX, double byY) {
        if (super.mouseScrolled(mouseX, mouseY, byX, byY)) {
            return true;
        }
        scrolled = Math.clamp(Math.round(scrolled) - Math.signum(byY), 0, rows.last());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        boolean typing = typing();
        if (grip.pageKey(key, !typing) || super.keyPressed(key, scan, modifiers)) {
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            write();
            return true;
        }
        if (!typing && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return typing;
    }

    private void turnTo(LineWay tab) {
        if (!tab.id().equals(way)) {
            way = tab.id();
            source.choose(line, way);
            settings.forEach(each -> removeWidget(each.widget()));
            settings.clear();
            creatures = false;
            search.setValue("");
            scrolled = 0;
            read();
            showPicked();
        }
    }

    /** Writes, and is done. When it cannot be written it says why once and stays; a price too high says it by itself. */
    private void write() {
        LineOffer offer = source.offer(line, way);
        LinePress press = source.write(line, way);
        if (press.taken()) {
            onClose();
            return;
        }
        if (offer.state() == LineOffer.State.SHORT) {
            write.blink();
        }
        else {
            say(press.why());
        }
        read();
    }

    /** Why a click did nothing, once over the hotbar; what stands there stays when there is nothing to say of it. */
    private static void say(@Nullable Component why) {
        if (why != null && !why.getString().isEmpty()) {
            OwHud.say(why, true);
        }
    }

    private boolean within(double x, double y) {
        return x >= left && x < left + wide && y >= top - PickLook.TAB_RISE && y < bottom;
    }

    private int tabAt(double x, double y) {
        for (int i = 0; i < tabs.size(); i++) {
            int tabX = left + PickLook.TAB_X + i * PickLook.TAB_STEP;
            if (x >= tabX && x < tabX + PickLook.TAB_WIDTH && y >= top - PickLook.TAB_RISE && y < top) {
                return i;
            }
        }
        return -1;
    }

    /** Null also for an empty place. */
    @Nullable
    private LineEntry entryAt(double x, double y) {
        int column = (int) Math.floor((x - left - PickLook.MARGIN) / PickLook.SLOT_SIZE);
        int row = (int) Math.floor((y - top - PickLook.GRID_Y) / PickLook.SLOT_SIZE);
        int index = (row + (int) Math.round(scrolled)) * PickLook.COLUMNS + column;
        return column < 0 || column >= PickLook.COLUMNS || row < 0 || row >= rows.inSight() || index >= entries.size()
                || entries.get(index).isGap() ? null : entries.get(index);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean hidesSkillBar() {
        return false;
    }

    // ---------------------------------------------------------------------------------------------- the picture
    /** The world stays in sight. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        LineControl.Picker picker = picker();
        if (picker == null) {
            return;
        }
        CreatureIcon.nextFrame();
        for (int i = 0; i < tabs.size(); i++) {
            if (!tabs.get(i).id().equals(way)) {
                tab(g, i, PickLook.TAB, PickLook.TAB_HEIGHT);
            }
        }
        g.blitSprite(PickLook.WINDOW, left, top, wide, bottom - top);
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).id().equals(way)) {
                tab(g, i, PickLook.TAB_SELECTED, PickLook.TAB_SELECTED_HEIGHT);
            }
        }
        Component title = picker.window().title();
        if (title != null) {
            g.drawString(font, title, left + PickLook.MARGIN, top + PickLook.TITLE_Y, OPAQUE | PickLook.TITLE);
        }
        grid(g, mouseX, mouseY);
        picked(g, picker);
        super.render(g, mouseX, mouseY, partial);
        if (mouse.moved(mouseX, mouseY)) {
            name(g, mouseX, mouseY);
        }
    }

    private void tab(GuiGraphics g, int i, ResourceLocation sprite, int height) {
        int x = left + PickLook.TAB_X + i * PickLook.TAB_STEP;
        int y = top - PickLook.TAB_RISE;
        g.blitSprite(sprite, x, y, PickLook.TAB_WIDTH, height);
        LineControl.Picker picker = (LineControl.Picker) tabs.get(i).controls().getFirst();
        LineIcons.draw(g, picker.window().tab(), x + PickLook.TAB_ICON_X, y + PickLook.TAB_ICON_Y);
    }

    private void grid(GuiGraphics g, int mouseX, int mouseY) {
        int x0 = left + PickLook.MARGIN;
        int y0 = top + PickLook.GRID_Y;
        int high = rows.inSight() * PickLook.SLOT_SIZE;
        g.blitSprite(PickLook.SLOT, x0, y0, PickLook.COLUMNS * PickLook.SLOT_SIZE, high);
        LineEntry hovered = entryAt(mouseX, mouseY);
        int first = (int) Math.round(scrolled) * PickLook.COLUMNS;
        for (int i = 0; i < PickLook.COLUMNS * rows.inSight(); i++) {
            int x = x0 + i % PickLook.COLUMNS * PickLook.SLOT_SIZE + 1;
            int y = y0 + i / PickLook.COLUMNS * PickLook.SLOT_SIZE + 1;
            if (creatures) {
                g.fill(x, y, x + LineIcons.SIZE, y + LineIcons.SIZE, OPAQUE | PickLook.CREATURE_GROUND);
            }
            if (first + i >= entries.size()) {
                continue;
            }
            LineEntry entry = entries.get(first + i);
            float light = entry.lock() == null ? 1 : PickLook.LOCKED_LIGHT;
            g.setColor(light, light, light, 1);
            LineIcons.draw(g, entry.icon(), x, y);
            // a thing that lies there has its number and its wear; one that is only named has neither
            if (entry.icon() instanceof LineIcon.Stack(ItemStack stack) && (stack.getCount() > 1 || stack.isBarVisible())) {
                g.renderItemDecorations(font, stack, x, y);
            }
            g.setColor(1, 1, 1, 1);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ICONS);
            if (entry == hovered) {
                g.fill(x, y, x + LineIcons.SIZE, y + LineIcons.SIZE, PickLook.HOVERED);
                g.renderOutline(x, y, LineIcons.SIZE, LineIcons.SIZE, PickLook.HOVERED_EDGE);
            }
            if (entry.picked()) {
                g.blitSprite(PickLook.SLOT_SELECTED, x - 2, y - 2, PickLook.SLOT_SELECTED_SIZE, PickLook.SLOT_SELECTED_SIZE);
            }
            g.pose().popPose();
        }
        if (grip.scrolls()) {
            g.blitSprite(PickLook.SCROLL_TRACK, left + PickLook.TRACK_X, y0, PickLook.TRACK_WIDTH, high);
            g.blitSprite(grip.held() || grip.overBar(mouseX, mouseY) ? PickLook.BUTTON_HIGHLIGHTED : PickLook.BUTTON,
                    left + PickLook.TRACK_X + 1, grip.thumbY(), PickLook.TRACK_WIDTH - 2, grip.thumb());
        }
    }

    /** What is picked, by the name the game has for it; a long one takes a second line. */
    private void picked(GuiGraphics g, LineControl.Picker picker) {
        if (!picker.picked()) {
            return;
        }
        int room = write.getX() - left - PickLook.MARGIN - PickLook.BEFORE_PRICE;
        List<Component> lines = SentenceBreak.lines(picker.word(), room,
                (text, style) -> font.getSplitter().stringWidth(FormattedText.of(text, style)));
        int y = foot + PickLook.BUTTON_TEXT_Y - (lines.size() - 1) * LinesLook.LINE / 2;
        for (Component each : lines) {
            g.drawString(font, each, left + PickLook.MARGIN, y, OPAQUE | PickLook.NAME);
            y += LinesLook.LINE;
        }
    }

    /** What the mouse is on, by its name and nothing more, as in any bag. */
    private void name(GuiGraphics g, int mouseX, int mouseY) {
        LineEntry entry = entryAt(mouseX, mouseY);
        if (entry != null) {
            g.renderTooltip(font, font.split(entry.name(), PickLook.NAME_WIDEST), PickWindow::namePlace, mouseX, mouseY);
        }
    }

    /** Where the name begins, its frame lying round it: below the mouse, so that the slot it is on stays in sight. */
    private static Vector2ic namePlace(int screenWidth, int screenHeight, int mouseX, int mouseY, int width, int height) {
        int frame = TooltipRenderUtil.PADDING_LEFT + 1;
        int x = Math.min(mouseX + PickLook.NAME_RIGHT, screenWidth - width - 2 * frame);
        int y = mouseY + PickLook.NAME_BELOW;
        if (y + height + 2 * frame > screenHeight) {
            y = mouseY - PickLook.NAME_ABOVE - height - 2 * frame;
        }
        return new Vector2i(Math.max(0, x) + frame, Math.max(0, y) + frame);
    }

    /** A button's ground: lighter under the mouse, and framed when the keys have come to it. */
    private static void stone(GuiGraphics g, AbstractButton button, ResourceLocation plain, ResourceLocation lit) {
        g.blitSprite(button.isHovered() ? lit : plain, button.getX(), button.getY(), button.getWidth(), button.getHeight());
        if (button.isFocused()) {
            g.renderOutline(button.getX(), button.getY(), button.getWidth(), button.getHeight(), PickLook.FOCUSED);
        }
    }

    /** The words of a button that sets something, in its middle. */
    private void words(GuiGraphics g, AbstractButton button, int colour, boolean shadow) {
        g.drawString(font, button.getMessage(), button.getX() + (button.getWidth() - font.width(button.getMessage())) / 2,
                button.getY() + PickLook.BUTTON_TEXT_Y, OPAQUE | colour, shadow);
    }

    // ---------------------------------------------------------------------------------------------- its buttons and its field
    /** One of a few words: a press goes on to the next, the right button or Shift back, and the scroll both ways. */
    private final class ChoiceButton extends AbstractButton implements Setting {
        private LineControl.Choice choice;
        private int breadth;

        ChoiceButton(LineControl.Choice first) {
            super(0, 0, 0, PickLook.CHOICE_HEIGHT, first.word());
            choice = first;
            show(first);
        }

        @Override
        public AbstractWidget widget() {
            return this;
        }

        @Override
        public boolean show(LineControl control) {
            if (!(control instanceof LineControl.Choice now && now.id().equals(choice.id()) && now.options().size() > 1)) {
                return false;
            }
            choice = now;
            setMessage(now.word());
            breadth = Math.max(breadth, now.options().stream().mapToInt(option -> font.width(option.word())).max().orElse(0));
            return true;
        }

        @Override
        public int breadth() {
            return breadth;
        }

        /** The place of the word it is set to. */
        private int at() {
            for (int i = 0; i < choice.options().size(); i++) {
                if (choice.options().get(i).id().equals(choice.chosen())) {
                    return i;
                }
            }
            return 0;
        }

        private void go(int by) {
            change(choice.id(), new LineChange.Pick(choice.options().get(Math.floorMod(at() + by, choice.options().size())).id()));
        }

        @Override
        public void onPress() {
            go(hasShiftDown() ? -1 : 1);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && isMouseOver(mouseX, mouseY)) {
                playDownSound(minecraft.getSoundManager());
                go(-1);
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double byX, double byY) {
            if (byY == 0) {
                return false;
            }
            go(byY > 0 ? -1 : 1);
            return true;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            stone(g, this, PickLook.BUTTON, PickLook.BUTTON_HIGHLIGHTED);
            words(g, this, choice.options().get(at()).lock() == null ? PickLook.CHOICE_TEXT : PickLook.CANNOT_TEXT, true);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narration) {
            defaultButtonNarrationText(narration);
        }
    }

    /** Something that would not happen by itself: lit once he wants it. */
    private final class SwitchButton extends AbstractButton implements Setting {
        private LineControl.Switch one;
        private int breadth;

        SwitchButton(LineControl.Switch first) {
            super(0, 0, 0, PickLook.CHOICE_HEIGHT, first.name());
            one = first;
            show(first);
        }

        @Override
        public AbstractWidget widget() {
            return this;
        }

        @Override
        public boolean show(LineControl control) {
            if (!(control instanceof LineControl.Switch now && now.id().equals(one.id()))) {
                return false;
            }
            one = now;
            setMessage(now.name());
            breadth = Math.max(breadth, font.width(now.name()));
            return true;
        }

        @Override
        public int breadth() {
            return breadth;
        }

        @Override
        public void onPress() {
            change(one.id(), new LineChange.Pick(one.id()));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            boolean on = one.on();
            stone(g, this, on ? PickLook.WRITE : PickLook.BUTTON, on ? PickLook.WRITE_HIGHLIGHTED : PickLook.BUTTON_HIGHLIGHTED);
            words(g, this, on ? PickLook.WRITE_TEXT : one.lock() == null ? PickLook.CHOICE_TEXT : PickLook.CANNOT_TEXT, !on);
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return wrapDefaultNarrationMessage(CommonComponents.optionStatus(one.name(), one.on()));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narration) {
            defaultButtonNarrationText(narration);
        }
    }

    /** A sunken box to type into. */
    private static class Field extends EditBox {
        Field(Font font, int height, Component word, int longest) {
            super(font, 0, height, word);
            setBordered(false);
            setMaxLength(longest);
            setTextColor(PickLook.FIELD_TEXT);
            setHint(word.copy().withColor(PickLook.FIELD_HINT));
        }

        @Override
        public int getInnerWidth() {
            return width - 2 * PickLook.FIELD_TEXT_X;
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            super.onClick(mouseX - PickLook.FIELD_TEXT_X, mouseY);
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            g.blitSprite(PickLook.FIELD, getX(), getY(), width, height);
            g.pose().pushPose();
            g.pose().translate(PickLook.FIELD_TEXT_X, (height - PickLook.FIELD_LETTERS) / 2, 0);
            super.renderWidget(g, mouseX, mouseY, partial);
            g.pose().popPose();
        }
    }

    /** Writes it, for the price on it; plain stone while it cannot be written. */
    private final class WriteButton extends AbstractButton {
        @Nullable
        private LineOffer offer;
        @Nullable
        private FormattedCharSequence price;
        private boolean writes;
        private long blinksSince;

        WriteButton() {
            super(0, 0, 0, PickLook.WRITE_HEIGHT, WRITE_WORD);
            // Tab comes to it after the settings, which can be made later than it
            setTabOrderGroup(1);
        }

        void stand(LineOffer now) {
            if (now.equals(offer)) {
                return;
            }
            offer = now;
            price = now.priced() && now.souls() > 0 ? Component.literal(OwText.souls(now.souls())).getVisualOrderText() : null;
            writes = now.ready() || now.state() == LineOffer.State.ASKING;
            width = 2 * PickLook.WRITE_PADDING + font.width(WRITE_WORD)
                    + (price == null ? 0 : PickLook.BEFORE_PRICE + LinesLook.SOUL + font.width(price));
        }

        /** A press was turned down for the price. */
        void blink() {
            blinksSince = Util.getMillis();
        }

        @Override
        public void onPress() {
            write();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            stone(g, this, writes ? PickLook.WRITE : PickLook.BUTTON, writes ? PickLook.WRITE_HIGHLIGHTED : PickLook.BUTTON);
            int x = getX() + PickLook.WRITE_PADDING;
            int y = getY() + PickLook.BUTTON_TEXT_Y;
            g.drawString(font, WRITE_WORD, x, y, OPAQUE | (writes ? PickLook.WRITE_TEXT : PickLook.CANNOT_TEXT), !writes);
            if (price != null) {
                x += font.width(WRITE_WORD) + PickLook.BEFORE_PRICE;
                int alpha = Math.round(255 * LinesLook.blink(Util.getMillis() - blinksSince));
                GuiSprites.draw(g.pose(), LinesLook.SOUL_SPRITE, x, y - 1, LinesLook.SOUL_SIZE, LinesLook.SOUL_SIZE,
                        ARGB32.color(alpha, 0xFFFFFF));
                g.drawString(font, price, x + LinesLook.SOUL, y,
                        ARGB32.color(alpha, writes ? PickLook.WRITE_PRICE : PickLook.CANNOT_PRICE), !writes);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narration) {
            defaultButtonNarrationText(narration);
        }
    }
}
