package rotp.addons.bdth.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.lwjgl.glfw.GLFW;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.network.BdthPayloads;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;

/**
 * The ghost computer on the ROTP paper window: a row of commands in the player's language, a scrollback of the
 * answers, and a prompt that takes the player's own words for the commands and structures (GhostTerminal), with the
 * commands typed before on Up and Down. Searching for a structure opens a list of their names.
 */
public class GhostComputerScreen extends Screen {
    private static final String KEY = "computer.burningdownthehouse.";
    private static final List<String> COMMANDS = List.of("players", "ghosts", "time", "stand", "structure", "help");
    private static final int MAX_WIDTH = 320;
    private static final int MAX_HEIGHT = 224;
    private static final int PAD = 8;
    private static final int GAP = 4;
    private static final int LINE = 10;
    private static final int WHEEL_STEP = 20;
    private static final int CLOSE = 14;

    private final GhostTerminal<Component> terminal = new GhostTerminal<>();
    /** The ink of each of the terminal's lines: answers dark, the player's own lines and notices lighter. */
    private final List<Integer> colors = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<PaperKit.Action> structureButtons = new ArrayList<>();
    private final Map<String, String> commandWords = new HashMap<>();
    private final Map<String, String> structureWords = new HashMap<>();
    private PaperKit.Field input;
    private PaperKit.Action structureChip;
    private String typed = "";
    private boolean picking;
    private double logScroll;
    private double pickScroll;
    private int left;
    private int top;
    private int windowWidth;
    private int windowHeight;
    private int areaLeft;
    private int areaRight;
    private int areaTop;
    private int areaBottom;
    private int pickColumns = 1;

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
            return areaBottom - areaTop;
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
    }, 12);

    private record Row(FormattedCharSequence text, int color) {}

    public GhostComputerScreen() {
        super(Component.translatable("screen.burningdownthehouse.computer"));
        terminal.add(Component.translatable(KEY + "welcome"));
        colors.add(PaperKit.INK);
    }

    @Override
    protected void init() {
        super.init();
        windowWidth = Math.min(MAX_WIDTH, width - 16);
        windowHeight = Math.min(MAX_HEIGHT, height - 16);
        left = (width - windowWidth) / 2;
        top = (height - windowHeight) / 2;
        int right = left + windowWidth - PAD;
        learnWords();

        PaperKit.Action close = new PaperKit.Action(right - CLOSE, top + 5, CLOSE, CLOSE, Component.literal("×"), this::onClose);
        close.setTooltip(Tooltip.create(Component.translatable("screen.burningdownthehouse.computer.close")));
        addRenderableWidget(close);

        int x = left + PAD;
        int y = top + 22;
        for (String command : COMMANDS) {
            Component label = Component.translatable(KEY + "command." + command);
            int w = font.width(label) + 12;
            if (x > left + PAD && x + w > right) {
                x = left + PAD;
                y += PaperKit.CONTROL_HEIGHT + GAP;
            }
            PaperKit.Action button = new PaperKit.Action(x, y, w, PaperKit.CONTROL_HEIGHT, label, () -> chip(command));
            button.setTooltip(Tooltip.create(Component.translatable(KEY + "command." + command + ".tip")));
            addRenderableWidget(button);
            if (command.equals("structure")) {
                structureChip = button;
            }
            x += w + GAP;
        }
        areaTop = y + PaperKit.CONTROL_HEIGHT + 7;

        int prompt = font.width("> ") + 2;
        int inputY = top + windowHeight - PAD - PaperKit.CONTROL_HEIGHT;
        input = new PaperKit.Field(font, Component.translatable("screen.burningdownthehouse.computer.prompt"));
        input.setMaxLength(GhostComputerService.MAX_QUERY_LENGTH);
        input.place(left + PAD + prompt, inputY, windowWidth - 2 * PAD - prompt, PaperKit.CONTROL_HEIGHT);
        input.setHint(Component.translatable("screen.burningdownthehouse.computer.prompt").withColor(PaperKit.INK_FAINT & 0xFFFFFF));
        input.setValue(typed);
        input.setResponder(value -> typed = value);
        addRenderableWidget(input);
        setInitialFocus(input);

        areaLeft = left + PAD;
        areaRight = right - PaperKit.SCROLL_BAR_WIDTH - 2;
        areaBottom = inputY - 7;

        structureButtons.clear();
        int widest = 0;
        for (String structure : GhostTerminal.STRUCTURES) {
            widest = Math.max(widest, font.width(structureName(structure)) + 12);
        }
        int areaWidth = areaRight - areaLeft;
        pickColumns = Math.max(1, Math.min(4, (areaWidth + GAP) / (Math.min(widest, areaWidth) + GAP)));
        int buttonWidth = (areaWidth - (pickColumns - 1) * GAP) / pickColumns;
        for (String structure : GhostTerminal.STRUCTURES) {
            Component name = structureName(structure);
            PaperKit.Action button = new PaperKit.Action(0, 0, buttonWidth, PaperKit.CONTROL_HEIGHT, name,
                    () -> pick(structure));
            addRenderableWidget(button);
            structureButtons.add(button);
        }
        structureChip.setPressed(picking);
        rewrap();
        logScroll = maxLogScroll();
        pickScroll = Mth.clamp(pickScroll, 0.0D, maxPickScroll());
        placeStructureButtons();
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

    private static Component structureName(String structure) {
        return Component.translatable(KEY + "structure." + structure);
    }

    private void chip(String command) {
        switch (command) {
            case "stand" -> {
                input.setValue(Language.getInstance().getOrDefault(KEY + "command.stand") + " ");
                setFocused(input);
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
        structureChip.setPressed(show);
        placeStructureButtons();
        if (!show) {
            setFocused(input);
        }
    }

    private void placeStructureButtons() {
        int step = PaperKit.CONTROL_HEIGHT + GAP;
        for (int i = 0; i < structureButtons.size(); i++) {
            PaperKit.Action button = structureButtons.get(i);
            int x = areaLeft + (i % pickColumns) * (button.getWidth() + GAP);
            int y = areaTop + (i / pickColumns) * step - (int) pickScroll;
            button.setPosition(x, y);
            button.visible = picking && y >= areaTop && y + PaperKit.CONTROL_HEIGHT <= areaBottom;
        }
    }

    private double maxPickScroll() {
        int rowsNeeded = (GhostTerminal.STRUCTURES.size() + pickColumns - 1) / pickColumns;
        return Math.max(0, rowsNeeded * (PaperKit.CONTROL_HEIGHT + GAP) - GAP - (areaBottom - areaTop));
    }

    private double maxLogScroll() {
        return Math.max(0, rows.size() * LINE - (areaBottom - areaTop));
    }

    /** Sends a query; false, and a line saying so, when the server would not answer yet. */
    private boolean send(String shown, String query) {
        long now = Util.getMillis();
        if (!terminal.maySend(now)) {
            add(Component.translatable(KEY + "too_fast"), PaperKit.INK_FAINT);
            return false;
        }
        terminal.sent(now);
        terminal.remember(shown);
        add(Component.literal("> " + shown), PaperKit.INK_SOFT);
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
        return grip.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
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
            add(localize(line), PaperKit.INK);
        }
    }

    private void add(Component line, int color) {
        boolean atEnd = logScroll >= maxLogScroll() - 0.5D;
        terminal.add(line);
        colors.add(color);
        while (colors.size() > terminal.lines().size()) {
            colors.remove(0);
        }
        rewrap();
        if (atEnd || color != PaperKit.INK) {
            logScroll = maxLogScroll();
        }
    }

    private void rewrap() {
        rows.clear();
        int wrap = Math.max(40, areaRight - areaLeft);
        List<Component> lines = terminal.lines();
        for (int i = 0; i < lines.size(); i++) {
            int color = i < colors.size() ? colors.get(i) : PaperKit.INK;
            for (FormattedCharSequence text : font.split(lines.get(i), wrap)) {
                rows.add(new Row(text, color));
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

    private int barX() {
        return left + windowWidth - PAD - PaperKit.SCROLL_BAR_WIDTH;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        PaperKit.text(graphics, font, title, left + PAD, top + 9, PaperKit.INK);
        if (!picking) {
            graphics.enableScissor(areaLeft, areaTop, areaRight, areaBottom);
            int y = areaTop - (int) logScroll;
            for (Row row : rows) {
                if (y + LINE > areaTop && y < areaBottom) {
                    PaperKit.text(graphics, font, row.text(), areaLeft, y + 1, row.color());
                }
                y += LINE;
            }
            graphics.disableScissor();
        }
        double max = picking ? maxPickScroll() : maxLogScroll();
        double amount = picking ? pickScroll : logScroll;
        PaperKit.scrollShadows(graphics, areaLeft, areaTop, areaRight, areaBottom, amount > 0.5D, max > 0 && amount < max - 0.5D);
        grip.bar(barX(), areaTop, PaperKit.SCROLL_BAR_WIDTH, areaBottom - areaTop)
                .area(areaLeft, areaTop, barX() + PaperKit.SCROLL_BAR_WIDTH, areaBottom)
                .renderPaper(graphics, mouseX, mouseY);
        PaperKit.text(graphics, font, Component.literal(">"), left + PAD, input.getY() + (PaperKit.CONTROL_HEIGHT - 8) / 2,
                PaperKit.INK);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blitSprite(PaperKit.WINDOW, left, top, windowWidth, windowHeight);
        graphics.fill(left + PAD, areaTop - 4, left + windowWidth - PAD, areaTop - 3, PaperKit.LINE_SOFT);
        graphics.fill(left + PAD, areaBottom + 3, left + windowWidth - PAD, areaBottom + 4, PaperKit.LINE_SOFT);
    }
}
