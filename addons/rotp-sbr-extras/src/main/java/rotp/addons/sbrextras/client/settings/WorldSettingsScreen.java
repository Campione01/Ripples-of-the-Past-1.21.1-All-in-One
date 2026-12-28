package rotp.addons.sbrextras.client.settings;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import rotp.addons.sbrextras.ExtrasConfig;
import rotp.addons.sbrextras.ExtrasConfig.Camps;
import rotp.addons.sbrextras.ExtrasConfig.Chance;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;

/**
 * The world's own settings (serverconfig/rotp_sbr_extras-server.toml) on paper. The single-player host saves them on the
 * integrated server thread through FeatureState.save; everyone else reads the synced values.
 */
public final class WorldSettingsScreen extends Screen {
    static final String TEXT = "rotp_sbr_extras.configuration.";
    private static final int ROW = 22;
    private static final int HEADER = 18;
    private static final int CONTROL_WIDTH = 64;
    private static final int WHEEL_STEP = 22;
    private static final String[] CAMP_PATHS = {"worldgen.camps.spacing", "worldgen.camps.separation",
            "worldgen.camps.villagerWeight", "worldgen.camps.banditWeight", "worldgen.camps.abandonedVillagerWeight",
            "worldgen.camps.abandonedBanditWeight"};

    private final Screen parent;
    @Nullable private final FeatureState state;
    private final boolean editable;
    @Nullable private final ExtrasConfig start;
    private final Set<Feature> enabled = EnumSet.noneOf(Feature.class);
    private boolean uniqueNumbers;
    private final List<Row> rows = new ArrayList<>();
    private final HoverTip hover = HoverTip.onPaper();
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return scroll;
        }

        @Override
        public double max() {
            return maxScroll();
        }

        @Override
        public double viewport() {
            return listBottom - listTop;
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0.0D, maxScroll());
        }
    }, ROW);
    private int left;
    private int top;
    private int windowWidth;
    private int windowHeight;
    private int listTop;
    private int listBottom;
    private int contentHeight;
    private double scroll;
    @Nullable private PaperKit.Action done;
    @Nullable private Component problem;

    public WorldSettingsScreen(Screen parent) {
        super(Component.translatable(TEXT + "worldSettings.screen"));
        this.parent = parent;
        Minecraft mc = Minecraft.getInstance();
        state = mc.player != null ? ExtrasClient.current() : null;
        IntegratedServer server = mc.getSingleplayerServer();
        editable = state != null && server != null && mc.player != null
                && server.isSingleplayerOwner(mc.player.getGameProfile());
        if (state != null) {
            ExtrasConfig config = state.configured();
            enabled.addAll(config.enabled());
            uniqueNumbers = config.uniqueNumbers();
            start = config;
        }
        else {
            start = null;
        }
    }

    /** The number boxes need the screen's font, which only exists once init() runs; a resize keeps the typed values. */
    private void buildRows() {
        if (state == null || start == null || !rows.isEmpty()) return;
        rows.add(new Header("features", null));
        for (Feature feature : Feature.values()) rows.add(new Toggle(feature.path, feature));
        rows.add(new Header("camps", TEXT + "placementPending"));
        Camps camps = start.camps();
        int[] values = {camps.spacing(), camps.separation(), camps.villager(), camps.bandit(),
                camps.abandonedVillager(), camps.abandonedBandit()};
        Camps active = state.camps();
        int[] current = {active.spacing(), active.separation(), active.villager(), active.bandit(),
                active.abandonedVillager(), active.abandonedBandit()};
        for (int i = 0; i < CAMP_PATHS.length; i++) {
            rows.add(new NumberRow(CAMP_PATHS[i], Integer.toString(values[i]), Integer.toString(current[i]), false));
        }
        rows.add(new Header("loot", null));
        for (Chance chance : Chance.values()) {
            rows.add(new NumberRow(chance.path, percent(start.loot().get(chance)), null, true));
        }
        rows.add(new Header("race", null));
        rows.add(new Toggle("race.uniqueNumbers", null));
    }

    private static String percent(double fraction) {
        return BigDecimal.valueOf(fraction).movePointRight(2).stripTrailingZeros().toPlainString();
    }

    @Override
    protected void init() {
        buildRows();
        windowWidth = Math.min(width - 16, 400);
        windowHeight = Math.min(height - 16, 330);
        left = (width - windowWidth) / 2;
        top = (height - windowHeight) / 2;
        listTop = top + 26;
        listBottom = top + windowHeight - PaperKit.CONTROL_HEIGHT - 14;
        int y = 0;
        for (Row row : rows) {
            row.y = y;
            y += row.height();
            if (row instanceof NumberRow number) addWidget(number.field);
        }
        contentHeight = y;
        scroll = Mth.clamp(scroll, 0.0D, maxScroll());
        int buttonsY = top + windowHeight - PaperKit.CONTROL_HEIGHT - 8;
        int buttonWidth = Math.max(60, font.width(CommonComponents.GUI_DONE) + 16);
        if (editable) {
            done = addRenderableWidget(new PaperKit.Action(left + windowWidth - 12 - buttonWidth, buttonsY, buttonWidth,
                    PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_DONE, this::save));
            addRenderableWidget(new PaperKit.Action(left + windowWidth - 12 - 2 * buttonWidth - 4, buttonsY, buttonWidth,
                    PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_CANCEL, this::onClose));
        }
        else {
            addRenderableWidget(new PaperKit.Action(left + windowWidth - 12 - buttonWidth, buttonsY, buttonWidth,
                    PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_BACK, this::onClose));
        }
        validate();
    }

    private double maxScroll() {
        return Math.max(0, contentHeight - (listBottom - listTop));
    }

    private int barX() {
        return left + windowWidth - 8 - PaperKit.SCROLL_BAR_WIDTH;
    }

    private int controlX() {
        return barX() - 6 - CONTROL_WIDTH;
    }

    /** The edited values as a config, or null with the reason shown beside the buttons. */
    @Nullable
    private ExtrasConfig edited() {
        int[] camp = new int[CAMP_PATHS.length];
        Map<Chance, Double> loot = new EnumMap<>(Chance.class);
        for (Row row : rows) {
            if (!(row instanceof NumberRow number)) continue;
            BigDecimal value;
            try {
                value = new BigDecimal(number.field.getValue().trim());
            }
            catch (NumberFormatException e) {
                problem = Component.translatable(TEXT + "notNumber");
                return null;
            }
            if (number.percent) {
                loot.put(chanceOf(number.path), value.movePointLeft(2).doubleValue());
            }
            else {
                try {
                    camp[campIndex(number.path)] = value.intValueExact();
                }
                catch (ArithmeticException e) {
                    problem = Component.translatable(TEXT + "placementRange");
                    return null;
                }
            }
        }
        Camps camps;
        try {
            camps = new Camps(camp[0], camp[1], camp[2], camp[3], camp[4], camp[5]);
        }
        catch (IllegalArgumentException e) {
            problem = Component.translatable(TEXT + "placementRange");
            return null;
        }
        try {
            return new ExtrasConfig(enabled, camps, loot, uniqueNumbers);
        }
        catch (IllegalArgumentException e) {
            problem = Component.translatable(TEXT + "lootPool");
            return null;
        }
    }

    private static Chance chanceOf(String path) {
        for (Chance chance : Chance.values()) {
            if (chance.path.equals(path)) return chance;
        }
        throw new IllegalArgumentException(path);
    }

    private static int campIndex(String path) {
        for (int i = 0; i < CAMP_PATHS.length; i++) {
            if (CAMP_PATHS[i].equals(path)) return i;
        }
        throw new IllegalArgumentException(path);
    }

    private void validate() {
        problem = null;
        // Outside a world there are no rows to check, only the no-world line.
        boolean valid = state != null && edited() != null;
        if (done != null) done.active = valid;
    }

    private void save() {
        ExtrasConfig next = edited();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (next == null || server == null || !editable) return;
        server.execute(() -> FeatureState.save(server, next));
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blitSprite(PaperKit.WINDOW, left, top, windowWidth, windowHeight);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int y0 = listTop - (int) scroll;
        for (Row row : rows) {
            if (row instanceof NumberRow number) {
                int y = y0 + row.y + (ROW - PaperKit.CONTROL_HEIGHT) / 2;
                number.field.place(controlX(), y, CONTROL_WIDTH - (number.percent ? 10 : 0), PaperKit.CONTROL_HEIGHT);
                number.field.visible = SettingsListEdge.shows(y, PaperKit.CONTROL_HEIGHT, listTop, listBottom);
                number.field.setEditable(editable);
            }
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        Component name = title.copy().withStyle(ChatFormatting.BOLD);
        PaperKit.text(graphics, font, name, left + (windowWidth - font.width(name)) / 2, top + 9, PaperKit.INK);
        graphics.fill(left + 8, listTop - 3, left + windowWidth - 8, listTop - 2, PaperKit.LINE_SOFT);
        graphics.fill(left + 8, listBottom + 2, left + windowWidth - 8, listBottom + 3, PaperKit.LINE_SOFT);
        if (state == null) {
            Component none = Component.translatable(TEXT + "noWorld");
            PaperKit.text(graphics, font, none, left + (windowWidth - font.width(none)) / 2, listTop + 12, PaperKit.INK_SOFT);
        }
        boolean inList = mouseY >= listTop && mouseY < listBottom && !grip.held();
        graphics.enableScissor(left + 8, listTop, left + windowWidth - 8, listBottom);
        for (Row row : rows) {
            int y = y0 + row.y;
            if (!SettingsListEdge.shows(y, row.height(), listTop, listBottom)) continue;
            row.render(graphics, y, mouseX, mouseY, inList);
        }
        for (Row row : rows) {
            if (row instanceof NumberRow number && number.field.visible) {
                number.field.render(graphics, mouseX, mouseY, partialTick);
            }
        }
        graphics.disableScissor();
        double max = maxScroll();
        PaperKit.scrollShadows(graphics, left + 8, listTop, left + windowWidth - 8, listBottom, scroll > 0.5D,
                max > 0 && scroll < max - 0.5D);
        grip.bar(barX(), listTop, PaperKit.SCROLL_BAR_WIDTH, listBottom - listTop)
                .area(left + 8, listTop, barX(), listBottom)
                .renderPaper(graphics, mouseX, mouseY);
        Component note = problem != null ? problem : state != null && !editable ? Component.translatable(TEXT + "ownerOnly") : null;
        if (note != null) {
            int room = (editable ? windowWidth - 2 * (Math.max(60, font.width(CommonComponents.GUI_DONE) + 16)) - 4
                    : windowWidth - Math.max(60, font.width(CommonComponents.GUI_DONE) + 16)) - 32;
            String line = PaperKit.oneLine(font, note.getString(), room);
            int noteY = top + windowHeight - PaperKit.CONTROL_HEIGHT - 8 + (PaperKit.CONTROL_HEIGHT - 8) / 2;
            PaperKit.text(graphics, font, Component.literal(line), left + 12, noteY, problem != null ? PaperKit.ERROR : PaperKit.INK_SOFT);
            hover.offer(note, left + 12, noteY - 2, font.width(line), 12, mouseX, mouseY, () -> List.of(note));
        }
        hover.render(graphics, font, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (grip.mouseClicked(mouseX, mouseY, button)) return true;
        if (editable && button == 0 && mouseY >= listTop && mouseY < listBottom) {
            int y0 = listTop - (int) scroll;
            for (Row row : rows) {
                int y = y0 + row.y;
                if (row instanceof Toggle toggle && mouseY >= y && mouseY < y + ROW && mouseX >= left + 8 && mouseX < barX()) {
                    toggle.flip();
                    validate();
                    setFocused(null);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hover.cancel();
        return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean released = grip.mouseReleased(button);
        return super.mouseReleased(mouseX, mouseY, button) || released;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hover.cancel();
        scroll = Mth.clamp(scroll - scrollY * WHEEL_STEP, 0.0D, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (grip.pageKey(keyCode, !(getFocused() instanceof PaperKit.Field))) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private abstract class Row {
        int y;

        int height() {
            return ROW;
        }

        abstract void render(GuiGraphics graphics, int y, int mouseX, int mouseY, boolean inList);

        /** The setting's name on the left, cut to its room; the whole of it and its help wait in the hover box, if there is more than the row shows. */
        void label(GuiGraphics graphics, String path, int y, int mouseX, int mouseY, boolean inList, Supplier<List<Component>> help) {
            Component label = Component.translatable(TEXT + path);
            int room = controlX() - 8 - (left + 12);
            String text = PaperKit.oneLine(font, label.getString(), room);
            int textY = y + (ROW - 8) / 2;
            PaperKit.text(graphics, font, Component.literal(text), left + 12, textY, editable ? PaperKit.INK : PaperKit.INK_SOFT);
            if (inList) {
                hover.offer(path, left + 12, y, room, ROW, mouseX, mouseY, () -> {
                    List<Component> lines = help.get();
                    return lines.size() == 1 && text.equals(label.getString()) ? List.of() : lines;
                });
            }
        }

        List<Component> help(String path, @Nullable String extra) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable(TEXT + path).withStyle(ChatFormatting.BOLD));
            String tooltip = TEXT + path + ".tooltip";
            if (Language.getInstance().has(tooltip)) lines.add(Component.translatable(tooltip));
            if (extra != null) lines.add(Component.translatable(TEXT + extra).withColor(PaperKit.INK_SOFT & 0xFFFFFF));
            return lines;
        }
    }

    private final class Header extends Row {
        private final String section;
        @Nullable private final String note;

        Header(String section, @Nullable String note) {
            this.section = section;
            this.note = note;
        }

        @Override
        int height() {
            return HEADER;
        }

        @Override
        void render(GuiGraphics graphics, int y, int mouseX, int mouseY, boolean inList) {
            Component label = Component.translatable(TEXT + "section." + section).withStyle(ChatFormatting.BOLD);
            PaperKit.text(graphics, font, label, left + 12, y + 6, PaperKit.INK_SOFT);
            if (note != null) {
                Component text = Component.translatable(note);
                PaperKit.text(graphics, font, text, barX() - 6 - font.width(text), y + 6, PaperKit.INK_FAINT);
            }
        }
    }

    private final class Toggle extends Row {
        private final String path;
        @Nullable private final Feature feature;

        Toggle(String path, @Nullable Feature feature) {
            this.path = path;
            this.feature = feature;
        }

        boolean on() {
            return feature != null ? enabled.contains(feature) : uniqueNumbers;
        }

        void flip() {
            if (feature == null) uniqueNumbers = !uniqueNumbers;
            else if (!enabled.remove(feature)) enabled.add(feature);
        }

        @Override
        void render(GuiGraphics graphics, int y, int mouseX, int mouseY, boolean inList) {
            boolean over = inList && mouseY >= y && mouseY < y + ROW && mouseX >= left + 8 && mouseX < barX();
            if (over && editable) graphics.fill(left + 8, y, barX() - 2, y + ROW, PaperKit.HOVER);
            label(graphics, path, y, mouseX, mouseY, inList, () -> help(path, null));
            PaperKit.tickBox(graphics, controlX() + CONTROL_WIDTH - PaperKit.TICK_BOX, y + (ROW - PaperKit.TICK_BOX) / 2,
                    on(), editable, over && editable);
        }
    }

    private final class NumberRow extends Row {
        private final String path;
        @Nullable private final String current;
        private final boolean percent;
        private final NumberField field;

        NumberRow(String path, String value, @Nullable String current, boolean percent) {
            this.path = path;
            this.current = current;
            this.percent = percent;
            field = new NumberField(font, Component.translatable(TEXT + path));
            field.setValue(value);
            field.setResponder(typed -> validate());
        }

        @Override
        void render(GuiGraphics graphics, int y, int mouseX, int mouseY, boolean inList) {
            label(graphics, path, y, mouseX, mouseY, inList, () -> {
                List<Component> lines = help(path, percent ? "lootPool" : "placementRange");
                if (current != null && !current.equals(field.getValue().trim())) {
                    lines.add(Component.translatable(TEXT + "placementCurrent", current).withColor(PaperKit.INK_SOFT & 0xFFFFFF));
                }
                return lines;
            });
            if (percent) {
                PaperKit.text(graphics, font, Component.literal("%"), controlX() + CONTROL_WIDTH - 7,
                        y + (ROW - 8) / 2, PaperKit.INK_SOFT);
            }
        }
    }

    /** A number box that turns its edge red while the page cannot be saved and greys out for a guest. */
    private final class NumberField extends PaperKit.Field {
        NumberField(net.minecraft.client.gui.Font font, Component name) {
            super(font, name);
            setMaxLength(12);
            setFilter(text -> text.matches("[0-9.]*"));
        }

        @Override
        public void setEditable(boolean shown) {
            super.setEditable(shown);
            this.editable = shown;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            valid = problem == null || !isFocused();
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        protected boolean clicked(double mouseX, double mouseY) {
            return SettingsListEdge.inside(mouseY, listTop, listBottom) && super.clicked(mouseX, mouseY);
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return SettingsListEdge.inside(mouseY, listTop, listBottom) && super.isMouseOver(mouseX, mouseY);
        }
    }
}
