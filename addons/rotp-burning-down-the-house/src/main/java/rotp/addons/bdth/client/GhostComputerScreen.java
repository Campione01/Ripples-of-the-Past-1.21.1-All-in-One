package rotp.addons.bdth.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.client.GhostComputerLayout.Rect;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.network.BdthPayloads;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.ScrollGrip;

/**
 * The ghost computer in the 1.16 Hamon window, in Burning Down the House's colours: the commands on buttons in the
 * player's language, a screen of the answers, and a prompt that takes the player's own words for the commands and
 * structures (GhostTerminal), with the commands typed before on Up and Down. Searching for a structure shows their names
 * in place of the answers.
 */
public class GhostComputerScreen extends Screen {
    private static final String KEY = "computer.burningdownthehouse.";
    private static final List<String> COMMANDS = List.of("players", "ghosts", "time", "stand", "structure", "help");
    private static final int WHEEL_STEP = 20;
    private static final int LINE = GhostComputerLayout.LINE;
    private static final int CONTROL = GhostComputerLayout.CONTROL;
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED =
            ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");

    /** How a line of the screen reads: the computer's answer, the player's own line, or the screen's own notice. */
    private enum Kind { ANSWER, OWN, NOTICE }

    private final GhostTerminal<Component> terminal = new GhostTerminal<>();
    private final List<Kind> kinds = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<Button> structureButtons = new ArrayList<>();
    private final Map<String, String> commandWords = new HashMap<>();
    private final Map<String, String> structureWords = new HashMap<>();
    private EditBox input;
    private String typed = "";
    private boolean picking;
    /** A button handed the keys to the prompt during this click. */
    private boolean promptWanted;
    private double logScroll;
    private double pickScroll;
    private HamonTheme theme;
    private GhostComputerLayout layout = GhostComputerLayout.of(0, 0, 0, COMMANDS.size(), 0, 0,
            GhostTerminal.STRUCTURES.size());

    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return picking ? pickScroll : logScroll;
        }

        @Override
        public double max() {
            return picking ? maxPickScroll() : maxLogScroll();
        }

        @Override
        public double viewport() {
            return layout.area().h();
        }

        @Override
        public void scrollTo(double amount) {
            if (picking) {
                pickScroll = Mth.clamp(amount, 0.0D, maxPickScroll());
                placeStructureButtons();
            }
            else {
                logScroll = Mth.clamp(amount, 0.0D, maxLogScroll());
            }
        }
    }, HamonLayout.MIN_THUMB);

    private record Row(FormattedCharSequence text, Kind kind) {}

    public GhostComputerScreen() {
        super(Component.translatable("screen.burningdownthehouse.computer"));
        terminal.add(Component.translatable(KEY + "welcome"));
        kinds.add(Kind.ANSWER);
    }

    @Override
    protected void init() {
        super.init();
        theme = HamonThemes.of(burningDownTheHouse());
        learnWords();
        int widestCommand = 0;
        for (String command : COMMANDS) {
            widestCommand = Math.max(widestCommand, font.width(commandName(command)));
        }
        int widest = 0;
        for (String structure : GhostTerminal.STRUCTURES) {
            widest = Math.max(widest, font.width(structureName(structure)) + 12);
        }
        layout = GhostComputerLayout.of(width, height, widestCommand, COMMANDS.size(), font.width("> ") + 2, widest,
                GhostTerminal.STRUCTURES.size());

        for (int i = 0; i < COMMANDS.size(); i++) {
            String command = COMMANDS.get(i);
            Rect at = layout.commands().get(i);
            Button button = command.equals("structure")
                    ? new PickerButton(at, commandName(command), () -> chip(command))
                    : Button.builder(commandName(command), pressed -> chip(command))
                            .bounds(at.x(), at.y(), at.w(), at.h()).build();
            addRenderableWidget(button);
        }

        Rect field = layout.field();
        input = new EditBox(font, field.x() + 4, field.y() + 6, field.w() - 8, 12, title);
        input.setBordered(false);
        input.setMaxLength(GhostComputerService.MAX_QUERY_LENGTH);
        input.setValue(typed);
        input.setResponder(value -> typed = value);
        addRenderableWidget(input);
        setInitialFocus(input);

        structureButtons.clear();
        for (String structure : GhostTerminal.STRUCTURES) {
            Button button = Button.builder(structureName(structure), pressed -> pick(structure))
                    .bounds(0, 0, layout.pickWidth(structureButtons.size()), CONTROL).build();
            addRenderableWidget(button);
            structureButtons.add(button);
        }
        rewrap();
        logScroll = maxLogScroll();
        pickScroll = Mth.clamp(pickScroll, 0.0D, maxPickScroll());
        placeStructureButtons();
    }

    @Nullable
    private static StandSkin burningDownTheHouse() {
        return StandSkinsLoader.getInstance() == null ? null
                : StandSkinsLoader.getInstance().getDefaultSkin(BdthAddon.BURNING_DOWN_THE_HOUSE.getId());
    }

    // the commands' and structures' names in the shown language, lower case, to their protocol words
    private void learnWords() {
        Language language = Language.getInstance();
        commandWords.clear();
        structureWords.clear();
        for (String command : COMMANDS) {
            commandWords.put(language.getOrDefault(KEY + "command." + command).toLowerCase(Locale.ROOT), command);
        }
        for (String structure : GhostTerminal.STRUCTURES) {
            structureWords.put(language.getOrDefault(KEY + "structure." + structure).toLowerCase(Locale.ROOT), structure);
        }
    }

    private static Component commandName(String command) {
        return Component.translatable(KEY + "command." + command);
    }

    private static Component structureName(String structure) {
        return Component.translatable(KEY + "structure." + structure);
    }

    private void chip(String command) {
        switch (command) {
            case "stand" -> {
                input.setValue(Language.getInstance().getOrDefault(KEY + "command.stand") + " ");
                focusPrompt();
            }
            case "structure" -> showPicker(!picking);
            default -> send(Component.translatable(KEY + "command." + command).getString(), command);
        }
    }

    private void pick(String structure) {
        if (send(structureName(structure).getString(), "structure " + structure)) {
            showPicker(false);
        }
    }

    private void showPicker(boolean show) {
        picking = show;
        placeStructureButtons();
        if (!show) {
            focusPrompt();
        }
    }

    // a key on a button lands here at once; a click is followed by vanilla focusing the clicked button, so
    // mouseClicked hands the keys back to the prompt after it
    private void focusPrompt() {
        promptWanted = true;
        setFocused(input);
    }

    private void placeStructureButtons() {
        for (int i = 0; i < structureButtons.size(); i++) {
            Button button = structureButtons.get(i);
            int y = layout.pickY(i, pickScroll);
            button.setPosition(layout.pickX(i), y);
            button.visible = picking && layout.pickShown(y);
        }
    }

    private double maxPickScroll() {
        return layout.maxPickScroll();
    }

    private double maxLogScroll() {
        return layout.maxLogScroll(rows.size());
    }

    /** Sends a query; false, and a line saying so, when the server would not answer yet. */
    private boolean send(String shown, String query) {
        long now = Util.getMillis();
        if (!terminal.maySend(now)) {
            add(Component.translatable(KEY + "too_fast"), Kind.NOTICE);
            return false;
        }
        terminal.sent(now);
        terminal.remember(shown);
        add(Component.literal("> " + shown), Kind.OWN);
        PacketDistributor.sendToServer(new BdthPayloads.ComputerQuery(query));
        return true;
    }

    private void submit() {
        String line = input.getValue().trim();
        if (line.isEmpty()) {
            return;
        }
        if (send(line, GhostTerminal.toProtocol(line, commandWords, structureWords))) {
            input.setValue("");
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && picking) {
            showPicker(false);
            return true;
        }
        if (input.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                submit();
                return true;
            }
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
                String value = key == GLFW.GLFW_KEY_UP ? terminal.older(input.getValue()) : terminal.newer(input.getValue());
                input.setValue(value);
                input.moveCursorToEnd(false);
                return true;
            }
        }
        if (grip.pageKey(key, !input.isFocused())) {
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double amount = picking ? pickScroll : logScroll;
        if (picking) {
            pickScroll = Mth.clamp(amount - scrollY * WHEEL_STEP, 0.0D, maxPickScroll());
            placeStructureButtons();
        }
        else {
            logScroll = Mth.clamp(amount - scrollY * WHEEL_STEP, 0.0D, maxLogScroll());
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        promptWanted = false;
        if (grip.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        boolean clicked = super.mouseClicked(mouseX, mouseY, button);
        if (promptWanted) {
            setFocused(input);
        }
        return clicked;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean released = grip.mouseReleased(button);
        return super.mouseReleased(mouseX, mouseY, button) || released;
    }

    /** Answers from the server: the structures they name in the player's language. */
    public void addResult(List<Component> lines) {
        for (Component line : lines) {
            add(localize(line), Kind.ANSWER);
        }
    }

    private void add(Component line, Kind kind) {
        boolean atEnd = logScroll >= maxLogScroll() - 0.5D;
        terminal.add(line);
        kinds.add(kind);
        while (kinds.size() > terminal.lines().size()) {
            kinds.remove(0);
        }
        rewrap();
        if (atEnd || kind != Kind.ANSWER) {
            logScroll = maxLogScroll();
        }
    }

    private void rewrap() {
        rows.clear();
        int wrap = Math.max(40, layout.textWidth());
        List<Component> lines = terminal.lines();
        for (int i = 0; i < lines.size(); i++) {
            Kind kind = i < kinds.size() ? kinds.get(i) : Kind.ANSWER;
            for (FormattedCharSequence text : font.split(lines.get(i), wrap)) {
                rows.add(new Row(text, kind));
            }
        }
    }

    private static Component localize(Component line) {
        if (!(line.getContents() instanceof TranslatableContents contents) || contents.getArgs().length == 0) {
            return line;
        }
        Object[] args = contents.getArgs().clone();
        String key = contents.getKey();
        if ((key.equals(KEY + "structure_found") || key.equals(KEY + "structure_none"))
                && args[0] instanceof String structure && GhostTerminal.STRUCTURES.contains(structure)) {
            args[0] = structureName(structure);
        }
        else if (key.equals(KEY + "structure_unknown")) {
            List<String> names = new ArrayList<>();
            for (String structure : GhostTerminal.STRUCTURES) {
                names.add(structureName(structure).getString());
            }
            args[0] = String.join(Language.getInstance().getOrDefault(KEY + "separator", ", "), names);
        }
        else {
            return line;
        }
        return Component.translatable(key, args).setStyle(line.getStyle());
    }

    // the answers in the theme's text, the player's own lines softer, the screen's notice in the waiting colour
    private int color(Kind kind) {
        return switch (kind) {
            case ANSWER -> theme.text;
            case OWN -> theme.soft;
            case NOTICE -> theme.wait;
        };
    }

    // -- drawing: the inside, the answers, the bar and the prompt, then the frame and the title; the buttons over them

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, box(layout.inside()));
        Rect area = layout.area();
        if (!picking) {
            graphics.enableScissor(area.x(), area.y(), layout.textRight(), area.bottom());
            int y = area.y() - (int) logScroll;
            for (Row row : rows) {
                if (y + LINE > area.y() && y < area.bottom()) {
                    HamonWindow.text(graphics, font, theme, row.text(), area.x(), y + 1, color(row.kind()));
                }
                y += LINE;
            }
            graphics.disableScissor();
        }
        grip.bar(layout.scrollX(), area.y(), HamonLayout.SCROLL_BAR_WIDTH, area.h())
                .area(area.x(), area.y(), area.right(), area.bottom());
        grip.renderHamon(graphics, theme);
        Rect field = layout.field();
        graphics.blitSprite(input.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, field.x(), field.y(), field.w(), field.h());
        HamonWindow.text(graphics, font, theme, Component.literal(">"), layout.promptX(), field.y() + (CONTROL - 8) / 2,
                theme.text);
        HamonWindow.frame(graphics, theme, box(layout.window()));
        HamonWindow.title(graphics, font, title, box(layout.window()));
    }

    private static Box box(Rect rect) {
        return new Box(rect.x(), rect.y(), rect.w(), rect.h());
    }

    /** The Structure command: lit while its picker is shown, as a button under the mouse is. */
    private final class PickerButton extends Button {
        private PickerButton(Rect at, Component label, Runnable press) {
            super(at.x(), at.y(), at.w(), at.h(), label, pressed -> press.run(), DEFAULT_NARRATION);
        }

        @Override
        public boolean isHoveredOrFocused() {
            return picking || super.isHoveredOrFocused();
        }
    }
}
